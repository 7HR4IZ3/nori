package app.thraize.nori.data

import app.thraize.nori.core.config.CacheTtl
import app.thraize.nori.core.config.NoriConfig
import app.thraize.nori.data.pages.PageRequest
import app.thraize.nori.data.remote.ApiException
import app.thraize.nori.data.remote.HtmlFetcher
import app.thraize.nori.data.remote.nhentai.BlockedSearchTerms
import app.thraize.nori.data.remote.nhentai.NhCdn
import app.thraize.nori.data.remote.nhentai.NhGallery
import app.thraize.nori.data.remote.nhentai.NhListItem
import app.thraize.nori.data.remote.nhentai.displayTitle
import app.thraize.nori.data.remote.nhentai.isBlocked
import app.thraize.nori.data.remote.nhentai.isoFromEpochSeconds
import app.thraize.nori.data.remote.nhentai.languageCode
import app.thraize.nori.data.remote.nhentai.mediaUrl
import app.thraize.nori.data.remote.nhentai.names
import app.thraize.nori.data.remote.nhentai.pageFileName
import app.thraize.nori.data.remote.nhentai.parseCdn
import app.thraize.nori.data.remote.nhentai.parseGallery
import app.thraize.nori.data.remote.nhentai.parseList
import app.thraize.nori.data.remote.nhentai.parsePopular
import app.thraize.nori.data.source.ExtraSource
import app.thraize.nori.data.source.SourcePages
import app.thraize.nori.domain.Chapter
import app.thraize.nori.domain.ContentRating
import app.thraize.nori.domain.Manga
import app.thraize.nori.domain.MangaStatus
import app.thraize.nori.domain.MangaTag
import app.thraize.nori.domain.SourceKind
import io.ktor.http.encodeURLParameter
import kotlinx.coroutines.CancellationException
import kotlin.time.Duration.Companion.minutes

private const val PREFIX = "nh-"

fun nHentaiMangaId(galleryId: Int) = "$PREFIX$galleryId"

/** A gallery is one self-contained read, so it has exactly one chapter. */
fun nHentaiChapterId(galleryId: Int) = "$PREFIX$galleryId-1"

private val ID = Regex("""^nh-(\d{1,9})(?:-1)?$""")

/** The gallery number inside a manga id or the chapter id of its single chapter; null for anything else. */
fun nHentaiGalleryId(id: String): Int? = ID.matchEntire(id)?.groupValues?.get(1)?.toIntOrNull()

private val DEFAULT_CDN = NhCdn(
    imageServers = (1..4).map { "https://i$it.nhentai.net" },
    thumbServers = (1..4).map { "https://t$it.nhentai.net" },
)

/**
 * nhentai, through its documented v2 API (read-only, no key, no account). Adult only: it is available only in
 * Noir mode, every title is [ContentRating.Pornographic], and galleries tagged lolicon or shotacon are never
 * offered (see `BlockedTagIds`). A gallery is a one-chapter title.
 */
class NHentaiSource(
    private val http: HtmlFetcher,
) : ExtraSource {
    override val kind = SourceKind.NHentai

    private val base = NoriConfig.NHENTAI_API
    private val listCache = TtlCache<String, List<NhListItem>>(10.minutes)
    private val galleryCache = TtlCache<Int, NhGallery>(10.minutes)
    private val cdnCache = TtlCache<Unit, NhCdn>(60.minutes)

    override fun forget() {
        listCache.clear()
        galleryCache.clear()
        http.forget()
    }

    override suspend fun popular(limit: Int): List<Manga> =
        cards(listCache.getOrLoad("popular") { parsePopular(http.get("$base/galleries/popular", CacheTtl.LIST)) }, limit)

    override suspend fun latest(limit: Int): List<Manga> =
        cards(listCache.getOrLoad("latest") { parseList(http.get("$base/galleries?per_page=${PAGE.coerceAtLeast(limit)}", CacheTtl.LIST)) }, limit)

    override suspend fun search(query: String, limit: Int): List<Manga> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        // A bare number is a gallery code: open it directly.
        if (q.all { it.isDigit() } && q.length <= 9) {
            return try {
                listOf(manga(nHentaiMangaId(q.toInt())))
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException.Http) {
                if (e.status == 404) emptyList() else throw e
            } catch (e: ApiException.Source) {
                emptyList() // blocked or malformed
            }
        }
        return cards(searchList(q), limit)
    }

    override suspend fun byGenre(genre: String, limit: Int): List<Manga> = genrePage(genre, 0, limit)

    override suspend fun popularPage(page: Int, limit: Int): List<Manga> {
        if (page == 0) return popular(limit)
        // After "popular right now": the most popular English galleries, as far down as you care to scroll.
        val items = listCache.getOrLoad("popular:$page") {
            parseList(http.get("$base/galleries/tagged?tag_id=$ENGLISH_TAG&sort=popular&page=$page&per_page=$PAGE", CacheTtl.LIST))
        }
        return cards(items, limit)
    }

    override suspend fun latestPage(page: Int, limit: Int): List<Manga> =
        cards(listCache.getOrLoad("latest:$page") { parseList(http.get("$base/galleries?page=${page + 1}&per_page=$PAGE", CacheTtl.LIST)) }, limit)

    override suspend fun genrePage(genre: String, page: Int, limit: Int): List<Manga> =
        cards(searchList("tag:\"${genre.trim().lowercase()}\"", page + 1), limit)

    override suspend fun similar(manga: Manga, limit: Int): List<Manga> {
        val id = nHentaiGalleryId(manga.id) ?: return emptyList()
        val related = listCache.getOrLoad("related:$id") { parseList(http.get("$base/galleries/$id/related", CacheTtl.LIST)) }
        return cards(related, limit)
    }

    override suspend fun manga(id: String): Manga = gallery(id).toManga()

    override suspend fun chapters(mangaId: String): List<Chapter> {
        val gallery = gallery(mangaId)
        return listOf(
            Chapter(
                id = nHentaiChapterId(gallery.id),
                mangaId = nHentaiMangaId(gallery.id),
                number = null,
                volume = null,
                title = null,
                language = gallery.languageCode() ?: "ja",
                pages = gallery.numPages,
                group = gallery.scanlator?.takeIf { it.isNotBlank() } ?: "nhentai",
                publishedAt = isoFromEpochSeconds(gallery.uploadDate),
            ),
        )
    }

    override suspend fun pages(chapterId: String, quality: ImageQuality): SourcePages {
        val gallery = gallery(chapterId)
        if (gallery.pages.isEmpty()) throw ApiException.Source("nhentai returned no pages for this gallery")
        val servers = cdn().imageServers.ifEmpty { DEFAULT_CDN.imageServers }
        val server = servers[gallery.id % servers.size]
        val ordered = gallery.pages.sortedBy { it.number }
        return SourcePages(ordered.map { pageFileName(it.path) }) { i ->
            PageRequest(mediaUrl(server, ordered[i].path), reportToMangaDexNetwork = false)
        }
    }

    private suspend fun gallery(id: String): NhGallery {
        val gid = nHentaiGalleryId(id) ?: throw ApiException.Source("Not an nhentai gallery")
        val gallery = galleryCache.getOrLoad(gid) { parseGallery(http.get("$base/galleries/$gid", CacheTtl.DETAIL)) }
        if (gallery.isBlocked()) throw ApiException.Source("This gallery is not available in Nori")
        return gallery
    }

    private suspend fun cdn(): NhCdn = try {
        cdnCache.getOrLoad(Unit) { parseCdn(http.get("$base/cdn", CacheTtl.DICTIONARY)) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        DEFAULT_CDN
    }

    private suspend fun searchList(query: String, page: Int = 1): List<NhListItem> =
        listCache.getOrLoad("q:$page:${query.lowercase()}") {
            parseList(http.get("$base/search?query=${"$query $BlockedSearchTerms".encodeURLParameter(spaceToPlus = true)}&sort=popular&page=$page", CacheTtl.SEARCH))
        }

    private suspend fun cards(items: List<NhListItem>, limit: Int): List<Manga> {
        val thumbs = cdn().thumbServers.ifEmpty { DEFAULT_CDN.thumbServers }
        return items.asSequence()
            .filterNot { it.isBlocked() }
            .take(limit)
            .map { it.toManga(thumbs[it.id % thumbs.size]) }
            .toList()
    }

    private fun NhListItem.toManga(thumbServer: String) = Manga(
        id = nHentaiMangaId(id),
        title = displayTitle(),
        description = "",
        coverFile = thumbnail.takeIf { it.isNotBlank() }?.let { mediaUrl(thumbServer, it) },
        authors = emptyList(),
        status = MangaStatus.Completed,
        year = null,
        contentRating = ContentRating.Pornographic,
        tags = emptyList(),
        originalLanguage = "ja",
    )

    private suspend fun NhGallery.toManga(): Manga {
        val thumbs = cdn().thumbServers.ifEmpty { DEFAULT_CDN.thumbServers }
        val cover = (cover ?: thumbnail)?.path?.takeIf { it.isNotBlank() }?.let { mediaUrl(thumbs[id % thumbs.size], it) }
        val info = buildList {
            names("parody").takeIf { it.isNotEmpty() }?.let { add("Parody: ${it.joinToString(", ")}") }
            names("character").takeIf { it.isNotEmpty() }?.let { add("Characters: ${it.take(12).joinToString(", ")}") }
            names("language").takeIf { it.isNotEmpty() }?.let { add("Language: ${it.joinToString(", ")}") }
            add("$numPages pages · $numFavorites favorites")
        }
        return Manga(
            id = nHentaiMangaId(id),
            title = displayTitle(),
            description = info.joinToString("\n"),
            coverFile = cover,
            authors = (names("artist") + names("group")).distinct(),
            status = MangaStatus.Completed,
            year = uploadDate.takeIf { it > 0 }?.let { yearOf(it) },
            contentRating = ContentRating.Pornographic,
            tags = names("tag").map { MangaTag(id = "${PREFIX}tag-${it.lowercase().replace(' ', '-')}", name = it, group = "genre") },
            originalLanguage = "ja",
        )
    }

    private fun yearOf(epochSeconds: Long): Int? = isoFromEpochSeconds(epochSeconds)?.take(4)?.toIntOrNull()

    private companion object {
        const val PAGE = 25

        /** nhentai's "english" language tag. */
        const val ENGLISH_TAG = 12227
    }
}
