package app.thraize.nori.data

import app.thraize.nori.core.config.CacheTtl
import app.thraize.nori.core.config.NoriConfig
import app.thraize.nori.data.pages.PageRequest
import app.thraize.nori.data.remote.ApiException
import app.thraize.nori.data.remote.HtmlFetcher
import app.thraize.nori.data.remote.mangapill.MpCard
import app.thraize.nori.data.remote.mangapill.chapterNumber
import app.thraize.nori.data.remote.mangapill.parseCards
import app.thraize.nori.data.remote.mangapill.parseChapters
import app.thraize.nori.data.remote.mangapill.parsePages
import app.thraize.nori.data.remote.mangapill.parseTitlePage
import app.thraize.nori.data.source.ExtraSource
import app.thraize.nori.data.source.SourcePages
import app.thraize.nori.domain.Chapter
import app.thraize.nori.domain.ContentRating
import app.thraize.nori.domain.Manga
import app.thraize.nori.domain.MangaStatus
import app.thraize.nori.domain.MangaTag
import app.thraize.nori.domain.SourceKind
import io.ktor.http.encodeURLParameter
import kotlin.time.Duration.Companion.minutes

private const val PREFIX = "pl-"

fun mangaPillMangaId(id: Int) = "$PREFIX$id"
fun mangaPillChapterId(key: String) = "$PREFIX$key"

/** `pl-2` -> 2 (a chapter id, `pl-2-11201000`, is not a title id) */
fun mangaPillTitleId(mangaId: String): Int? = mangaId.removePrefix(PREFIX).takeIf { '-' !in it }?.toIntOrNull()

/** `pl-2-11201000` -> `2-11201000` */
fun mangaPillChapterKey(chapterId: String): String? = chapterId.removePrefix(PREFIX).takeIf { Regex("""\d+-\d+""").matches(it) }

/** Tags that mark a title as not safe for work; the title page's rating follows them. */
internal val ADULT_TAGS = setOf("hentai", "smut", "adult", "erotica", "pornographic", "mature")
internal val SUGGESTIVE_TAGS = setOf("ecchi", "harem", "yaoi", "yuri")

internal fun ratingFor(tags: List<String>): ContentRating {
    val lower = tags.map { it.lowercase() }
    return when {
        lower.any { it in ADULT_TAGS } -> ContentRating.Pornographic
        lower.any { it in SUGGESTIVE_TAGS } -> ContentRating.Suggestive
        else -> ContentRating.Safe
    }
}

/**
 * MangaPill: full runs of licensed series, read as HTML. Unlicensed copies, so this source is the
 * highest-risk one: keep it out of anything distributed publicly. The chapter list has no dates.
 */
class MangaPillSource(
    private val html: HtmlFetcher,
) : ExtraSource {
    override val kind = SourceKind.MangaPill

    private val base = "https://mangapill.com"
    private val listCache = TtlCache<String, List<MpCard>>(10.minutes)
    private val detailCache = TtlCache<Int, Manga>(10.minutes)
    private val chapterCache = TtlCache<Int, List<Chapter>>(10.minutes)

    override fun forget() {
        listCache.clear()
        detailCache.clear()
        chapterCache.clear()
        html.forget()
    }

    override suspend fun popular(limit: Int): List<Manga> =
        listCache.getOrLoad("home") { parseCards(html.get("$base/", CacheTtl.LIST)) }.take(limit).map { it.toDomain() }

    /** MangaPill's pages carry no dated updates feed, so it adds nothing to "recently updated". */
    override suspend fun latest(limit: Int): List<Manga> = emptyList()

    override suspend fun byGenre(genre: String, limit: Int): List<Manga> =
        listCache.getOrLoad("g:${genre.lowercase()}") { parseCards(html.get("$base/search?genre=${genre.encodeURLParameter()}", CacheTtl.LIST)) }
            .take(limit).map { it.toDomain() }

    override suspend fun search(query: String, limit: Int): List<Manga> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        return listCache.getOrLoad("q:${q.lowercase()}") { parseCards(html.get("$base/search?q=${q.encodeURLParameter()}", CacheTtl.SEARCH)) }
            .take(limit).map { it.toDomain() }
    }

    override suspend fun manga(id: String): Manga {
        val no = mangaPillTitleId(id) ?: throw ApiException.Source("Not a MangaPill title")
        return detailCache.getOrLoad(no) {
            val page = parseTitlePage(html.get("$base/manga/$no/x", CacheTtl.CHAPTERS)) ?: throw ApiException.Source("MangaPill has no such title")
            Manga(
                id = mangaPillMangaId(no),
                title = page.name,
                description = page.description,
                coverFile = page.cover,
                authors = emptyList(),
                status = when (page.status) {
                    "publishing" -> MangaStatus.Ongoing
                    "finished" -> MangaStatus.Completed
                    "on hiatus" -> MangaStatus.Hiatus
                    "discontinued" -> MangaStatus.Cancelled
                    else -> MangaStatus.Unknown
                },
                year = page.year,
                contentRating = ratingFor(page.genres),
                tags = page.genres.map(::genreTag),
                originalLanguage = "ja",
            )
        }
    }

    override suspend fun chapters(mangaId: String): List<Chapter> {
        val no = mangaPillTitleId(mangaId) ?: throw ApiException.Source("Not a MangaPill title")
        return chapterCache.getOrLoad(no) {
            val links = parseChapters(html.get("$base/manga/$no/x", CacheTtl.CHAPTERS))
            normalizeChapters(
                links.map { link ->
                    Chapter(
                        id = mangaPillChapterId(link.key),
                        mangaId = mangaPillMangaId(no),
                        number = chapterNumber(link.label),
                        volume = null,
                        title = link.label.takeIf { chapterNumber(it) == null },
                        language = "en",
                        pages = 0,
                        group = "MangaPill",
                        // The site prints no dates.
                        publishedAt = null,
                    )
                },
            )
        }
    }

    /** Newest chapters by number: the site has no dates to sort on. */
    override suspend fun recent(mangaId: String, count: Int): List<Chapter> = chapters(mangaId).take(count)

    override suspend fun similar(manga: Manga, limit: Int): List<Manga> {
        val genre = manga.tags.firstOrNull()?.name ?: return emptyList()
        val own = mangaPillTitleId(manga.id)
        return listCache.getOrLoad("g:${genre.lowercase()}") { parseCards(html.get("$base/search?genre=${genre.encodeURLParameter()}", CacheTtl.LIST)) }
            .filter { it.id != own }.take(limit).map { it.toDomain() }
    }

    override suspend fun pages(chapterId: String, quality: ImageQuality): SourcePages {
        val key = mangaPillChapterKey(chapterId) ?: throw ApiException.Source("Not a MangaPill chapter")
        val urls = parsePages(html.get("$base/chapters/$key/x"))
        if (urls.isEmpty()) throw ApiException.Source("MangaPill returned no pages for this chapter")
        return SourcePages(urls.map { it.substringBefore('?').substringAfterLast('/') }) { i ->
            // The image CDN only answers requests that name the site.
            PageRequest(urls[i], headers = mapOf("Referer" to NoriConfig.MANGAPILL_WEB), reportToMangaDexNetwork = false)
        }
    }

    private fun MpCard.toDomain() = Manga(
        id = mangaPillMangaId(id),
        title = name,
        description = "",
        coverFile = cover,
        authors = emptyList(),
        status = when (status) {
            "publishing" -> MangaStatus.Ongoing
            "finished" -> MangaStatus.Completed
            "on hiatus" -> MangaStatus.Hiatus
            "discontinued" -> MangaStatus.Cancelled
            else -> MangaStatus.Unknown
        },
        year = year,
        contentRating = ContentRating.Safe,
        tags = emptyList(),
        originalLanguage = "ja",
    )

    private fun genreTag(name: String) = MangaTag(id = "${PREFIX}tag-${name.lowercase().replace(' ', '-')}", name = name, group = "genre")
}
