package app.thraize.nori.data

import app.thraize.nori.data.remote.AniListApi
import app.thraize.nori.data.remote.ApiException
import app.thraize.nori.data.remote.bestAniListMatch
import app.thraize.nori.data.remote.mangaplus.MangaPlusApi
import app.thraize.nori.data.remote.mangaplus.MpLanguage
import app.thraize.nori.data.remote.mangaplus.MpQuality
import app.thraize.nori.data.remote.mangaplus.MpTitle
import app.thraize.nori.data.remote.mangaplus.mangaPlusLanguage
import app.thraize.nori.data.remote.mangaplus.mpLanguageOf
import app.thraize.nori.data.pages.PageRequest
import app.thraize.nori.data.source.ExtraSource
import app.thraize.nori.data.source.SourcePages
import app.thraize.nori.domain.Chapter
import app.thraize.nori.domain.SourceKind
import app.thraize.nori.domain.Manga
import app.thraize.nori.domain.MangaStats
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.ExperimentalTime

/**
 * MANGA Plus as a second place to read. MangaDex hides what publishers license, and MANGA Plus
 * carries a lot of those titles, free and in English: One Piece, Jujutsu Kaisen, Kaiju No. 8...
 * Only chapters MANGA Plus itself serves for free are listed; its subscription-only middle
 * chapters are never touched.
 *
 * A title belongs to one MANGA Plus language edition, so browsing follows the user's first
 * reading language MANGA Plus publishes in (English otherwise).
 */
@OptIn(ExperimentalTime::class)
class MangaPlusSource(
    private val api: MangaPlusApi,
    private val settings: Settings,
) : ExtraSource {
    override val kind = SourceKind.MangaPlus

    private val rankingCache = TtlCache<String, List<MpTitle>>(15.minutes)
    private val latestCache = TtlCache<String, List<MpTitle>>(15.minutes)
    private val catalogCache = TtlCache<String, List<MpTitle>>(1.hours)
    private val detailCache = TtlCache<Int, MpDetailBundle>(10.minutes)
    private val genreListCache = TtlCache<String, List<app.thraize.nori.data.remote.mangaplus.MpAllTitlesV3Entry>>(1.hours)

    private class MpDetailBundle(val manga: Manga, val chapters: List<Chapter>, val genreSlugs: Set<String>)

    private val lang: MpLanguage get() = mangaPlusLanguage(settings.current.languages)

    override fun forget() {
        rankingCache.clear()
        latestCache.clear()
        detailCache.clear()
    }

    override suspend fun popular(limit: Int): List<Manga> {
        val l = lang
        return rankingCache.getOrLoad(l.code) { api.ranking(l) }.take(limit).map { it.toDomain() }
    }

    override suspend fun latest(limit: Int): List<Manga> {
        val l = lang
        return latestCache.getOrLoad(l.code) { api.latest(l) }.distinctBy { it.titleId }.take(limit).map { it.toDomain() }
    }

    /** Matches [query] against title and author in the language's whole catalog, best matches first. */
    override suspend fun search(query: String, limit: Int): List<Manga> {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) return emptyList()
        return catalog().asSequence()
            .mapNotNull { title ->
                val name = title.name.lowercase()
                val rank = when {
                    name == needle -> 0
                    name.startsWith(needle) -> 1
                    name.contains(needle) -> 2
                    title.author.orEmpty().lowercase().contains(needle) -> 3
                    else -> return@mapNotNull null
                }
                rank to title
            }
            .sortedBy { it.first }
            .take(limit)
            .map { it.second.toDomain() }
            .toList()
    }

    override suspend fun manga(id: String): Manga = detail(id).manga

    override suspend fun chapters(mangaId: String): List<Chapter> = detail(mangaId).chapters

    /** MANGA Plus names genres like "Battle / Action"; a plain "Action" matches any genre containing it. */
    override suspend fun byGenre(genre: String, limit: Int): List<Manga> {
        val l = lang
        return genreListCache.getOrLoad(l.code) { api.serializingWithGenres(l) }
            .filter { entry -> entry.genres.any { it.name.contains(genre, ignoreCase = true) } }
            .take(limit)
            .map { it.title.toDomain() }
    }

    /** Serialized titles sharing the most genres with [manga]. */
    override suspend fun similar(manga: Manga, limit: Int): List<Manga> {
        val l = lang
        val mine = detail(manga.id).genreSlugs
        if (mine.isEmpty()) return emptyList()
        return genreListCache.getOrLoad(l.code) { api.serializingWithGenres(l) }
            .filter { it.title.titleId != mangaPlusNumber(manga.id) }
            .map { entry -> entry to entry.genres.count { (it.slug.ifBlank { it.name }) in mine } }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .take(limit)
            .map { it.first.title.toDomain() }
    }

    override suspend fun pages(chapterId: String, quality: ImageQuality): SourcePages {
        val number = mangaPlusNumber(chapterId) ?: throw ApiException.Source("Not a MANGA Plus chapter")
        val viewer = api.viewer(number, lang, if (quality == ImageQuality.DataSaver) MpQuality.High else MpQuality.SuperHigh)
        val token = viewer.viewToken.orEmpty()
        // Ads and "next chapter" banners have no page entry; only art is kept.
        val pages = viewer.pages.mapNotNull { it.page }
        if (pages.isEmpty()) throw ApiException.Source("MANGA Plus returned no pages for this chapter")
        return SourcePages(pages.map { it.imageUrl.substringBefore('?').substringAfterLast('/') }) { i ->
            PageRequest(
                url = pages[i].imageUrl,
                headers = mapOf("Plus-Vw-Token" to token),
                xorKeyHex = pages[i].encryptionKey?.takeIf { it.isNotBlank() },
                reportToMangaDexNetwork = false,
            )
        }
    }

    private suspend fun catalog(): List<MpTitle> {
        val l = lang
        return catalogCache.getOrLoad(l.code) { api.allTitles(l) }
    }

    private suspend fun detail(id: String): MpDetailBundle {
        val titleId = mangaPlusNumber(id) ?: throw ApiException.Source("Not a MANGA Plus title")
        return detailCache.getOrLoad(titleId) {
            val d = api.titleDetail(titleId, lang)
            val edition = mpLanguageOf(d.title.language)
            val manga = d.toDomain()
            val now = Clock.System.now().epochSeconds
            val chapters = d.chapterGroups
                .flatMap { it.first + it.last }
                // Expired chapters are listed without a subtitle and have no pages left; scheduled ones aren't out yet.
                .filter { !it.isExpired && it.startTimeStamp <= now }
                .map { it.toDomain(manga.id, edition) }
            MpDetailBundle(manga, normalizeChapters(chapters), d.genres.map { it.slug.ifBlank { it.name } }.toSet())
        }
    }
}

/**
 * Community scores from AniList for titles whose own source has none (MANGA Plus). Matching is by
 * exact title, so a title AniList doesn't know simply has no score instead of someone else's.
 */
class CommunityScores(
    private val api: AniListApi,
) {
    private val cache = TtlCache<String, MangaStats>(6.hours)
    private val missing = TtlCache<String, Boolean>(1.hours)

    /** Scores by manga id for the titles that have a match; lookups are batched into few requests. */
    suspend fun forTitles(titles: Map<String, String>): Map<String, MangaStats> {
        val todo = titles.filterKeys { cache.peek(it) == null && missing.peek(it) == null }
        todo.entries.chunked(BATCH).forEach { chunk ->
            val results = api.search(chunk.map { it.value })
            chunk.zip(results).forEach { (entry, candidates) ->
                val match = bestAniListMatch(entry.value, candidates)
                if (match?.averageScore != null) {
                    cache.put(entry.key, MangaStats(rating = match.averageScore / 10.0, follows = match.favourites))
                } else {
                    missing.put(entry.key, true)
                }
            }
        }
        return titles.keys.mapNotNull { id -> cache.peek(id)?.let { id to it } }.toMap()
    }

    private companion object {
        const val BATCH = 8
    }
}
