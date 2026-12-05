package app.thraize.nori.data

import app.thraize.nori.data.pages.PageRequest
import app.thraize.nori.data.remote.ApiException
import app.thraize.nori.data.remote.normalizeTitle
import app.thraize.nori.data.remote.webtoon.WebtoonApi
import app.thraize.nori.data.remote.webtoon.WtCard
import app.thraize.nori.data.remote.webtoon.WtLanguage
import app.thraize.nori.data.remote.webtoon.parseCards
import app.thraize.nori.data.remote.webtoon.parseTitlePage
import app.thraize.nori.data.remote.webtoon.parseViewerImages
import app.thraize.nori.data.remote.webtoon.webtoonLanguage
import app.thraize.nori.data.source.ExtraSource
import app.thraize.nori.data.source.SourcePages
import app.thraize.nori.domain.Chapter
import app.thraize.nori.domain.ContentRating
import app.thraize.nori.domain.Manga
import app.thraize.nori.domain.MangaStatus
import app.thraize.nori.domain.MangaTag
import app.thraize.nori.domain.SourceKind
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

private const val PREFIX = "wt-"

fun webtoonMangaId(titleNo: Int) = "$PREFIX$titleNo"
fun webtoonChapterId(titleNo: Int, episodeNo: Int) = "$PREFIX$titleNo-$episodeNo"

/** `wt-123` -> 123 */
fun webtoonTitleNo(mangaId: String): Int? = mangaId.removePrefix(PREFIX).substringBefore('-').toIntOrNull()

/** `wt-123-45` -> (123, 45) */
fun webtoonEpisode(chapterId: String): Pair<Int, Int>? {
    val parts = chapterId.removePrefix(PREFIX).split('-')
    if (parts.size != 2) return null
    return (parts[0].toIntOrNull() ?: return null) to (parts[1].toIntOrNull() ?: return null)
}

/**
 * WEBTOON's editorial series (Originals), free episodes only. There is no public API, so browsing
 * reads the site's own pages and the chapter list comes from its mobile JSON endpoint; both can
 * change without notice, which is why the parsers are pure functions with tests.
 */
@OptIn(ExperimentalTime::class)
class WebtoonSource(
    private val api: WebtoonApi,
    private val settings: Settings,
) : ExtraSource {
    override val kind = SourceKind.Webtoon

    private val rankingCache = TtlCache<String, List<WtCard>>(15.minutes)
    private val searchCache = TtlCache<String, List<WtCard>>(10.minutes)
    private val detailCache = TtlCache<Int, Manga>(10.minutes)
    private val chapterCache = TtlCache<Int, List<Chapter>>(10.minutes)

    /** List entries carry the poster; a title page only has a square crop, so the poster is remembered. */
    private val posters = mutableMapOf<Int, String>()

    private val lang: WtLanguage get() = webtoonLanguage(settings.current.languages)

    override fun forget() {
        rankingCache.clear()
        searchCache.clear()
        detailCache.clear()
        chapterCache.clear()
        api.forget()
    }

    override suspend fun popular(limit: Int): List<Manga> = ranking("trending").take(limit).map { it.toDomain() }

    /** WEBTOON's pages carry no "recently updated" feed, so it adds nothing to those rows. */
    override suspend fun latest(limit: Int): List<Manga> = emptyList()

    override suspend fun byGenre(genre: String, limit: Int): List<Manga> {
        val wanted = normalizeTitle(genre)
        return (ranking("trending") + ranking("popular"))
            .filter { it.genre?.let(::normalizeTitle) == wanted }
            .distinctBy { it.titleNo }
            .take(limit)
            .map { it.toDomain() }
    }

    override suspend fun search(query: String, limit: Int): List<Manga> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val l = lang
        val cards = searchCache.getOrLoad("${l.code}|${q.lowercase()}") { parseCards(api.search(l, q)).also(::remember) }
        val needle = normalizeTitle(q)
        return cards
            .sortedBy { card ->
                val name = normalizeTitle(card.name)
                when {
                    name == needle -> 0
                    name.startsWith(needle) -> 1
                    else -> 2
                }
            }
            .take(limit)
            .map { it.toDomain() }
    }

    override suspend fun manga(id: String): Manga {
        val no = webtoonTitleNo(id) ?: throw ApiException.Source("Not a WEBTOON title")
        return detailCache.getOrLoad(no) {
            val l = lang
            val page = parseTitlePage(api.titlePage(l, no)) ?: throw ApiException.Source("WEBTOON has no such title")
            val schedule = page.schedule.uppercase()
            Manga(
                id = webtoonMangaId(no),
                title = page.name,
                description = page.summary,
                coverFile = posters[no] ?: page.cover,
                authors = page.authors,
                status = when {
                    "COMPLETED" in schedule -> MangaStatus.Completed
                    "HIATUS" in schedule -> MangaStatus.Hiatus
                    else -> MangaStatus.Ongoing
                },
                year = null,
                contentRating = ContentRating.Safe,
                tags = listOfNotNull(page.genre?.let(::genreTag)),
                originalLanguage = null,
            )
        }
    }

    override suspend fun chapters(mangaId: String): List<Chapter> {
        val no = webtoonTitleNo(mangaId) ?: throw ApiException.Source("Not a WEBTOON title")
        return chapterCache.getOrLoad(no) {
            val code = lang.code
            val now = Clock.System.now().toEpochMilliseconds()
            val chapters = api.episodes(no)
                .filter { it.exposureDateMillis <= now }
                .map { ep ->
                    Chapter(
                        id = webtoonChapterId(no, ep.episodeNo),
                        mangaId = webtoonMangaId(no),
                        number = ep.episodeNo.toString(),
                        volume = null,
                        title = decodeEpisodeTitle(ep.episodeTitle),
                        language = code,
                        // Known only once the episode is opened.
                        pages = 0,
                        group = "WEBTOON",
                        publishedAt = ep.exposureDateMillis.takeIf { it > 0 }?.let { Instant.fromEpochMilliseconds(it).toString() },
                    )
                }
            normalizeChapters(chapters)
        }
    }

    /** Other series from the same genre among what's trending and popular. */
    override suspend fun similar(manga: Manga, limit: Int): List<Manga> {
        val genre = manga.tags.firstOrNull()?.name ?: return emptyList()
        val own = webtoonTitleNo(manga.id)
        return (ranking("trending") + ranking("popular"))
            .filter { it.titleNo != own && it.genre.equals(genre, ignoreCase = true) }
            .distinctBy { it.titleNo }
            .take(limit)
            .map { it.toDomain() }
    }

    override suspend fun pages(chapterId: String, quality: ImageQuality): SourcePages {
        val (titleNo, episodeNo) = webtoonEpisode(chapterId) ?: throw ApiException.Source("Not a WEBTOON episode")
        val images = parseViewerImages(api.viewer(lang, titleNo, episodeNo))
        // A paid or locked episode renders no image list at all.
        if (images.isEmpty()) throw ApiException.Source("This episode isn't free to read")
        // The site serves a q90 re-encode by default; dropping the marker gives the original file.
        val urls = images.map { if (quality == ImageQuality.Original) it.removeQualityMarker() else it }
        return SourcePages(urls.map { it.substringBefore('?').substringAfterLast('/') }) { i -> PageRequest(urls[i], reportToMangaDexNetwork = false) }
    }

    private suspend fun ranking(tab: String): List<WtCard> {
        val l = lang
        return rankingCache.getOrLoad("${l.code}|$tab") { parseCards(api.ranking(l, tab)).also(::remember) }
    }

    private fun remember(cards: List<WtCard>) {
        cards.forEach { c -> c.cover?.let { posters[c.titleNo] = it } }
    }

    private fun WtCard.toDomain() = Manga(
        id = webtoonMangaId(titleNo),
        title = name,
        description = "",
        coverFile = cover,
        authors = listOfNotNull(author),
        status = MangaStatus.Unknown,
        year = null,
        contentRating = ContentRating.Safe,
        tags = listOfNotNull(genre?.let(::genreTag)),
        originalLanguage = null,
    )

    private fun genreTag(name: String) = MangaTag(id = "${PREFIX}tag-${name.lowercase().replace(' ', '-')}", name = name, group = "genre")
}

private fun String.removeQualityMarker(): String {
    val (path, query) = if ('?' in this) substringBefore('?') to substringAfter('?') else return this
    val kept = query.split('&').filterNot { it.startsWith("type=") }
    return if (kept.isEmpty()) path else "$path?${kept.joinToString("&")}"
}

/** Episode titles arrive with the site's own punctuation; the list shows them as the app's title line. */
private fun decodeEpisodeTitle(raw: String): String? = raw.trim().takeIf { it.isNotEmpty() }
