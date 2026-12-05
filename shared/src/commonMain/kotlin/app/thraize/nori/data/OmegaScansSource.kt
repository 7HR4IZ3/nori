package app.thraize.nori.data

import app.thraize.nori.core.config.CacheTtl
import app.thraize.nori.core.config.NoriConfig
import app.thraize.nori.data.pages.PageRequest
import app.thraize.nori.data.remote.ApiException
import app.thraize.nori.data.remote.HtmlFetcher
import app.thraize.nori.data.remote.cleanText
import app.thraize.nori.data.remote.omegascans.OmCard
import app.thraize.nori.data.remote.omegascans.OmSeries
import app.thraize.nori.data.remote.omegascans.OmTag
import app.thraize.nori.data.remote.omegascans.chapterNumber
import app.thraize.nori.data.remote.omegascans.parseCards
import app.thraize.nori.data.remote.omegascans.parseChapterImages
import app.thraize.nori.data.remote.omegascans.parseChapterPage
import app.thraize.nori.data.remote.omegascans.parseSeries
import app.thraize.nori.data.remote.omegascans.parseTags
import app.thraize.nori.data.source.ExtraSource
import app.thraize.nori.data.source.SourcePages
import app.thraize.nori.domain.Chapter
import app.thraize.nori.domain.ContentRating
import app.thraize.nori.domain.Manga
import app.thraize.nori.domain.MangaStatus
import app.thraize.nori.domain.MangaTag
import app.thraize.nori.domain.SourceKind
import io.ktor.http.encodeURLParameter
import io.ktor.http.encodeURLPath
import kotlin.time.Duration.Companion.minutes

private const val PREFIX = "om-"
private const val SEPARATOR = '~'

/** Series slugs are lowercase words joined by hyphens; anything else is not an Omega Scans id. */
private val SLUG = Regex("""[A-Za-z0-9][A-Za-z0-9_.-]*""")

fun omegaMangaId(seriesSlug: String) = "$PREFIX$seriesSlug"
fun omegaChapterId(seriesSlug: String, chapterSlug: String) = "$PREFIX$seriesSlug$SEPARATOR$chapterSlug"

fun omegaSeriesSlug(id: String): String? =
    id.removePrefix(PREFIX).substringBefore(SEPARATOR).takeIf { id.startsWith(PREFIX) && SLUG.matches(it) }

/** (series slug, chapter slug) of a chapter id; null for a manga id or anything malformed. */
fun omegaChapterSlugs(id: String): Pair<String, String>? {
    if (!id.startsWith(PREFIX) || SEPARATOR !in id) return null
    val series = id.removePrefix(PREFIX).substringBefore(SEPARATOR)
    val chapter = id.substringAfter(SEPARATOR)
    return if (SLUG.matches(series) && SLUG.matches(chapter)) series to chapter else null
}

/**
 * Omega Scans: adult manhwa, read through the JSON API its own website uses. Available only in Noir mode.
 * Some chapters sit behind the site's paywall for a few days; those are left out (Nori never works around a
 * paywall), so they appear in the list once the site frees them.
 */
class OmegaScansSource(
    private val http: HtmlFetcher,
) : ExtraSource {
    override val kind = SourceKind.OmegaScans

    private val base = NoriConfig.OMEGASCANS_API
    private val listCache = TtlCache<String, List<OmCard>>(10.minutes)
    private val seriesCache = TtlCache<String, OmSeries>(10.minutes)
    private val chapterCache = TtlCache<String, List<Chapter>>(10.minutes)
    private val tagCache = TtlCache<Unit, List<OmTag>>(60.minutes)

    override fun forget() {
        listCache.clear()
        seriesCache.clear()
        chapterCache.clear()
        http.forget()
    }

    override suspend fun popular(limit: Int): List<Manga> = list("", "total_views", limit)

    override suspend fun latest(limit: Int): List<Manga> = list("", "latest", limit)

    override suspend fun search(query: String, limit: Int): List<Manga> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        return list(q, "total_views", limit)
    }

    override suspend fun byGenre(genre: String, limit: Int): List<Manga> = genrePage(genre, 0, limit)

    override suspend fun popularPage(page: Int, limit: Int): List<Manga> = list("", "total_views", limit, page = page + 1)

    override suspend fun latestPage(page: Int, limit: Int): List<Manga> = list("", "latest", limit, page = page + 1)

    override suspend fun genrePage(genre: String, page: Int, limit: Int): List<Manga> {
        val tag = tagCache.getOrLoad(Unit) { parseTags(http.get("$base/tags", CacheTtl.DICTIONARY)) }
            .firstOrNull { it.name.equals(genre.trim(), ignoreCase = true) } ?: return emptyList()
        return list("", "total_views", limit, tagId = tag.id, page = page + 1)
    }

    override suspend fun similar(manga: Manga, limit: Int): List<Manga> {
        val own = omegaSeriesSlug(manga.id)
        val tag = manga.tags.firstOrNull()?.name ?: return emptyList()
        return byGenre(tag, limit + 1).filter { omegaSeriesSlug(it.id) != own }.take(limit)
    }

    override suspend fun manga(id: String): Manga = series(id).toManga()

    override suspend fun chapters(mangaId: String): List<Chapter> {
        val series = series(mangaId)
        return chapterCache.getOrLoad(series.slug) {
            val all = mutableListOf<Chapter>()
            var page = 1
            while (page <= MAX_PAGES) {
                val answer = parseChapterPage(http.get("$base/chapter/query?page=$page&perPage=$CHAPTERS_PER_PAGE&series_id=${series.id}", CacheTtl.CHAPTERS))
                all += answer.data.mapNotNull { it.toChapter(series.slug) }
                if (page >= answer.meta.lastPage) break
                page++
            }
            normalizeChapters(all)
        }
    }

    /** Only the newest few, in one request, for the Updates tab. */
    override suspend fun recent(mangaId: String, count: Int): List<Chapter> {
        val series = series(mangaId)
        return parseChapterPage(http.get("$base/chapter/query?page=1&perPage=${count.coerceIn(1, CHAPTERS_PER_PAGE) + 4}&series_id=${series.id}", CacheTtl.CHAPTERS))
            .data.mapNotNull { it.toChapter(series.slug) }
            .sortedByDescending { it.publishedAt.orEmpty() }
            .take(count)
    }

    override suspend fun pages(chapterId: String, quality: ImageQuality): SourcePages {
        val (series, chapter) = omegaChapterSlugs(chapterId) ?: throw ApiException.Source("Not an Omega Scans chapter")
        val urls = parseChapterImages(http.get("$base/chapter/${series.encodeURLPath()}/${chapter.encodeURLPath()}"))
        // The site answers a locked chapter with its paywall and no images.
        if (urls.isEmpty()) throw ApiException.Source("This chapter is still paid on Omega Scans. It opens here once the site makes it free.")
        return SourcePages(urls.map { it.substringBefore('?').substringAfterLast('/') }) { i ->
            PageRequest(urls[i], reportToMangaDexNetwork = false)
        }
    }

    private suspend fun series(id: String): OmSeries {
        val slug = omegaSeriesSlug(id) ?: throw ApiException.Source("Not an Omega Scans title")
        return seriesCache.getOrLoad(slug) { parseSeries(http.get("$base/series/${slug.encodeURLPath()}", CacheTtl.DETAIL)) }
    }

    private suspend fun list(text: String, order: String, limit: Int, tagId: Int? = null, page: Int = 1): List<Manga> {
        val key = "$order|${text.lowercase()}|$tagId|$page"
        val cards = listCache.getOrLoad(key) {
            val tags = tagId?.let { "&tags_ids=%5B$it%5D" }.orEmpty()
            parseCards(
                http.get(
                    "$base/query?page=$page&perPage=$LIST_SIZE&orderBy=$order&order=desc&series_type=Comic" +
                        "&query_string=${text.encodeURLParameter(spaceToPlus = true)}$tags",
                    if (text.isEmpty()) CacheTtl.LIST else CacheTtl.SEARCH,
                ),
            )
        }
        return cards.take(limit).map { it.toManga() }
    }

    private fun statusOf(raw: String?) = when (raw?.lowercase()) {
        "ongoing" -> MangaStatus.Ongoing
        "completed" -> MangaStatus.Completed
        "hiatus" -> MangaStatus.Hiatus
        "dropped", "canceled", "cancelled" -> MangaStatus.Cancelled
        else -> MangaStatus.Unknown
    }

    private fun OmCard.toManga() = Manga(
        id = omegaMangaId(slug),
        title = title,
        description = description?.let(::cleanText).orEmpty(),
        coverFile = thumbnail?.takeIf { it.startsWith("http") },
        authors = emptyList(),
        status = statusOf(status),
        year = null,
        contentRating = ContentRating.Pornographic,
        tags = emptyList(),
        originalLanguage = "ko",
    )

    private fun OmSeries.toManga() = Manga(
        id = omegaMangaId(slug),
        title = title,
        description = description?.let(::cleanText).orEmpty(),
        coverFile = thumbnail?.takeIf { it.startsWith("http") },
        authors = listOfNotNull(author, studio).flatMap { it.split('&', ',') }.map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
        status = statusOf(status),
        year = releaseYear?.trim()?.toIntOrNull(),
        contentRating = ContentRating.Pornographic,
        tags = tags.filter { it.name.isNotBlank() }.map { MangaTag(id = "${PREFIX}tag-${it.id}", name = it.name, group = "genre") },
        originalLanguage = "ko",
    )

    /** Null for a chapter that is still paid: it can't be read, so it isn't listed. */
    private fun app.thraize.nori.data.remote.omegascans.OmChapterRow.toChapter(seriesSlug: String): Chapter? {
        if (price > 0 || slug.isBlank()) return null
        val number = chapterNumber(name)
        return Chapter(
            id = omegaChapterId(seriesSlug, slug),
            mangaId = omegaMangaId(seriesSlug),
            number = number,
            volume = null,
            title = title?.takeIf { it.isNotBlank() } ?: name.takeIf { number == null },
            language = "en",
            pages = 0,
            group = "Omega Scans",
            publishedAt = createdAt,
        )
    }

    private companion object {
        const val LIST_SIZE = 40
        const val CHAPTERS_PER_PAGE = 100
        const val MAX_PAGES = 20
    }
}
