package app.thraize.nori.data

import app.thraize.nori.core.config.CacheTtl
import app.thraize.nori.data.pages.PageRequest
import app.thraize.nori.data.remote.ApiException
import app.thraize.nori.data.remote.HtmlFetcher
import app.thraize.nori.data.remote.weebcentral.WcCard
import app.thraize.nori.data.remote.weebcentral.chapterNumber
import app.thraize.nori.data.remote.weebcentral.coverUrl
import app.thraize.nori.data.remote.weebcentral.parseCards
import app.thraize.nori.data.remote.weebcentral.parseChapters
import app.thraize.nori.data.remote.weebcentral.parsePages
import app.thraize.nori.data.remote.weebcentral.parseSeriesPage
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

private const val PREFIX = "wc-"
private const val PAGE = 32
private val ULID = Regex("[0-9A-Z]{26}")

fun weebCentralMangaId(seriesId: String) = "$PREFIX$seriesId"
fun weebCentralChapterId(chapterId: String) = "$PREFIX$chapterId"

fun weebCentralSeriesId(mangaId: String): String? = mangaId.removePrefix(PREFIX).takeIf { ULID.matches(it) }

/**
 * WeebCentral: full runs of licensed series, read as HTML fragments. Unlicensed copies, so like
 * MangaPill it must stay out of anything distributed publicly. Do not send HTMX headers: the
 * search endpoint answers 500 to them.
 */
class WeebCentralSource(
    private val html: HtmlFetcher,
) : ExtraSource {
    override val kind = SourceKind.WeebCentral

    private val base = "https://weebcentral.com"
    private val listCache = TtlCache<String, List<WcCard>>(10.minutes)
    private val detailCache = TtlCache<String, Manga>(10.minutes)
    private val chapterCache = TtlCache<String, List<Chapter>>(10.minutes)

    override fun forget() {
        listCache.clear()
        detailCache.clear()
        chapterCache.clear()
        html.forget()
    }

    override suspend fun popular(limit: Int): List<Manga> = list("", "Popularity", limit)

    override suspend fun latest(limit: Int): List<Manga> = list("", "Latest Updates", limit)

    override suspend fun search(query: String, limit: Int): List<Manga> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        return list(q, "Best Match", limit)
    }

    override suspend fun manga(id: String): Manga {
        val series = weebCentralSeriesId(id) ?: throw ApiException.Source("Not a WeebCentral title")
        return detailCache.getOrLoad(series) {
            val page = parseSeriesPage(html.get("$base/series/$series/x", CacheTtl.DETAIL)) ?: throw ApiException.Source("WeebCentral has no such title")
            Manga(
                id = weebCentralMangaId(series),
                title = page.name,
                description = page.description,
                coverFile = coverUrl(series),
                authors = page.authors,
                status = when (page.status) {
                    "ongoing" -> MangaStatus.Ongoing
                    "complete", "completed" -> MangaStatus.Completed
                    "hiatus" -> MangaStatus.Hiatus
                    "canceled", "cancelled" -> MangaStatus.Cancelled
                    else -> MangaStatus.Unknown
                },
                year = page.year,
                contentRating = ratingFor(page.tags),
                tags = page.tags.map(::genreTag),
                originalLanguage = "ja",
            )
        }
    }

    override suspend fun chapters(mangaId: String): List<Chapter> {
        val series = weebCentralSeriesId(mangaId) ?: throw ApiException.Source("Not a WeebCentral title")
        return chapterCache.getOrLoad(series) {
            normalizeChapters(
                parseChapters(html.get("$base/series/$series/full-chapter-list", CacheTtl.CHAPTERS)).map { link ->
                    val number = chapterNumber(link.label)
                    Chapter(
                        id = weebCentralChapterId(link.id),
                        mangaId = weebCentralMangaId(series),
                        number = number,
                        volume = null,
                        title = link.label.takeIf { number == null },
                        language = "en",
                        pages = 0,
                        group = "WeebCentral",
                        publishedAt = link.publishedAt,
                    )
                },
            )
        }
    }

    override suspend fun popularPage(page: Int, limit: Int): List<Manga> = pageOf("", "Popularity", page, limit)

    override suspend fun latestPage(page: Int, limit: Int): List<Manga> = pageOf("", "Latest Updates", page, limit)

    override suspend fun genrePage(genre: String, page: Int, limit: Int): List<Manga> = try {
        listCache.getOrLoad("g:${genre.lowercase()}:$page") {
            parseCards(html.get("$base/search/data?${query("", "Popularity", PAGE, page * PAGE)}&included_tag=${genre.encodeURLParameter(spaceToPlus = true)}", CacheTtl.LIST))
        }.take(limit).map { it.toDomain() }
    } catch (e: ApiException.Http) {
        if (e.status == 400) emptyList() else throw e
    }

    override suspend fun byGenre(genre: String, limit: Int): List<Manga> = try {
        listCache.getOrLoad("t:${genre.lowercase()}") {
            parseCards(html.get("$base/search/data?${query("", "Popularity", 24)}&included_tag=${genre.encodeURLParameter(spaceToPlus = true)}", CacheTtl.LIST))
        }.take(limit).map { it.toDomain() }
    } catch (e: ApiException.Http) {
        // A genre this site doesn't have is answered with a 400 page: that is "none", not "down".
        if (e.status == 400) emptyList() else throw e
    }

    override suspend fun similar(manga: Manga, limit: Int): List<Manga> {
        val tag = manga.tags.firstOrNull()?.name ?: return emptyList()
        val own = weebCentralSeriesId(manga.id)
        return listCache.getOrLoad("t:${tag.lowercase()}") {
            parseCards(html.get("$base/search/data?${query("", "Popularity", 24)}&included_tag=${tag.encodeURLParameter(spaceToPlus = true)}", CacheTtl.LIST))
        }.filter { it.id != own }.take(limit).map { it.toDomain() }
    }

    override suspend fun pages(chapterId: String, quality: ImageQuality): SourcePages {
        val id = chapterId.removePrefix(PREFIX).takeIf { ULID.matches(it) } ?: throw ApiException.Source("Not a WeebCentral chapter")
        val urls = parsePages(html.get("$base/chapters/$id/images?is_prev=False&current_page=1&reading_style=long_strip"))
        if (urls.isEmpty()) throw ApiException.Source("WeebCentral returned no pages for this chapter")
        return SourcePages(urls.map { it.substringBefore('?').substringAfterLast('/') }) { i ->
            PageRequest(urls[i], reportToMangaDexNetwork = false)
        }
    }

    private suspend fun list(text: String, sort: String, limit: Int): List<Manga> =
        listCache.getOrLoad("$sort|${text.lowercase()}") { parseCards(html.get("$base/search/data?${query(text, sort, 32)}", if (text.isEmpty()) CacheTtl.LIST else CacheTtl.SEARCH)) }
            .take(limit).map { it.toDomain() }

    private suspend fun pageOf(text: String, sort: String, page: Int, limit: Int): List<Manga> =
        listCache.getOrLoad("$sort|${text.lowercase()}|p$page") {
            parseCards(html.get("$base/search/data?${query(text, sort, PAGE, page * PAGE)}", if (text.isEmpty()) CacheTtl.LIST else CacheTtl.SEARCH))
        }.take(limit).map { it.toDomain() }

    private fun query(text: String, sort: String, limit: Int, offset: Int = 0) =
        "text=${text.encodeURLParameter(spaceToPlus = true)}&limit=$limit&offset=$offset&sort=${sort.encodeURLParameter(spaceToPlus = true)}" +
            "&order=Descending&official=Any&display_mode=Full+Display"

    private fun WcCard.toDomain() = Manga(
        id = weebCentralMangaId(id),
        title = name,
        description = "",
        coverFile = coverUrl(id),
        authors = emptyList(),
        status = MangaStatus.Unknown,
        year = null,
        contentRating = ContentRating.Safe,
        tags = emptyList(),
        originalLanguage = "ja",
    )

    private fun genreTag(name: String) = MangaTag(id = "${PREFIX}tag-${name.lowercase().replace(' ', '-')}", name = name, group = "genre")
}
