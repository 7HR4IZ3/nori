package app.thraize.nori.data

import app.thraize.nori.data.remote.AtHomeDto
import app.thraize.nori.data.remote.MangaDexApi
import app.thraize.nori.data.remote.MangaOrder
import app.thraize.nori.data.remote.MangaQuery
import app.thraize.nori.data.remote.normalizeTitle
import app.thraize.nori.data.source.ExtraSource
import app.thraize.nori.data.source.SourceHealth
import app.thraize.nori.data.source.SourcePages
import app.thraize.nori.data.source.SourceStatus
import app.thraize.nori.data.remote.ApiException
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import app.thraize.nori.domain.Chapter
import app.thraize.nori.domain.Manga
import app.thraize.nori.domain.MangaStats
import app.thraize.nori.domain.MangaTag
import app.thraize.nori.domain.isMangaDexTag
import app.thraize.nori.domain.SourceKind
import app.thraize.nori.domain.source
import app.thraize.nori.domain.sourceOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.CoroutineContext
import kotlin.random.Random
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit

class MangaRepository(
    private val api: MangaDexApi,
    private val settings: Settings,
    /** Every other reading source that is installed; browse and search fan out to the ones that are on. */
    private val installed: List<ExtraSource>,
    private val scores: CommunityScores,
    private val health: SourceHealth = SourceHealth(),
    private val random: Random = Random.Default,
    /** Where source calls (and parsing their answers) run: off the main thread. Tests pass the empty context to keep their virtual clock. */
    private val workContext: CoroutineContext = Dispatchers.Default,
    /** Imported files: answers detail and chapter lookups for their ids, and is never part of browsing or search. */
    private val local: ExtraSource? = null,
) {
    /**
     * The sources that are on right now: everything installed, minus the adult-only ones unless Noir mode is on.
     * Read on every call, so switching Noir mode changes what the very next request fans out to.
     */
    private val extras: List<ExtraSource>
        get() = if (settings.current.noir) installed else installed.filterNot { it.kind.noirOnly }

    /** Whether each source is answering, learned from the calls below. */
    val sourceStatus: StateFlow<Map<SourceKind, SourceStatus>> get() = health.status

    /**
     * Pull to refresh: forget everything remembered about lists, titles and chapters, in MangaDex and every source,
     * so the reload that follows asks the sites again instead of answering from memory.
     */
    fun forgetCaches() {
        listCache.clear()
        mangaCache.clear()
        chapterCache.clear()
        recentCache.clear()
        alternativesCache.clear()
        api.forget()
        installed.forEach { it.forget() }
    }

    /** Forget recent failures: the next browse asks every source again (the Retry strip on Home). */
    fun retrySources() = health.forgetFailures()

    /** Asks every source for one title at once, so the status list is current. */
    suspend fun checkSources() {
        coroutineScope {
            launch { quietlyTracked(SourceKind.MangaDex) { search(MangaQuery(limit = 1)) } }
            extras.forEach { source -> launch { quietlyTracked(source.kind) { source.popular(1) } } }
        }
    }

    private suspend fun quietlyTracked(kind: SourceKind, block: suspend () -> Unit) {
        try {
            tracked(kind) { block() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // already recorded as offline
        }
    }

    private class Answer<T>(val value: T)

    /**
     * Runs a call against one source, records whether it answered, and gives up after [timeoutMs] so one
     * slow or hung source can never hold up what the others already have. Cancellation is not a failure.
     */
    private suspend fun <T> tracked(
        kind: SourceKind,
        timeoutMs: Long = BROWSE_TIMEOUT_MS,
        /** Browsing passes true: a source that just failed is skipped for a moment rather than waited on again. */
        skipIfDown: Boolean = false,
        block: suspend () -> T,
    ): T {
        if (kind == SourceKind.Local) return block() // on the device: no waiting, nothing to learn about its health
        if (skipIfDown && health.shouldSkip(kind)) {
            throw ApiException.Source(health.status.value[kind]?.detail ?: "Not responding")
        }
        return trackedCall(kind, timeoutMs, block)
    }

    private suspend fun <T> trackedCall(kind: SourceKind, timeoutMs: Long, block: suspend () -> T): T = try {
        // Run the call (and the parsing of what comes back: a big chapter list is megabytes of HTML) off the main thread.
        val answer = withTimeoutOrNull(timeoutMs) { Answer(withContext(workContext) { block() }) }
            ?: throw ApiException.Source("Took too long to answer")
        health.ok(kind)
        answer.value
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        health.failed(kind, e)
        throw e
    }

    private val listCache = TtlCache<MangaQuery, List<Manga>>()
    private val statsCache = TtlCache<String, MangaStats>()
    private val mangaCache = TtlCache<String, Manga>()
    private val chapterCache = TtlCache<String, List<Chapter>>()
    private val tagCache = TtlCache<Unit, List<MangaTag>>()
    private val recentCache = TtlCache<String, List<Chapter>>()
    private val alternativesCache = TtlCache<String, List<Manga>>(30.minutes)

    /** A chapter's at-home answer is good for about 15 minutes; 10 leaves room. */
    private val atHomeCache = TtlCache<String, AtHomeDto>(10.minutes)
    /** Feeds are fetched in parallel (and by the background worker), the cache itself isn't thread-safe. */
    private val recentLock = Mutex()

    suspend fun popular(limit: Int = 10) = browse(MangaOrder.FollowedCount, limit)
    suspend fun newReleases(limit: Int = 15) = browse(MangaOrder.CreatedAt, limit)
    suspend fun latestUpdates(limit: Int = 15) = browse(MangaOrder.LatestUploadedChapter, limit)
    suspend fun topRated(limit: Int = 15) = browse(MangaOrder.Rating, limit)

    /** The full MangaDex tag dictionary (genres, themes, formats). Fetched once, then cached. */
    suspend fun allTags(): List<MangaTag> = tagCache.getOrLoad(Unit) {
        api.tags().data
            .map { MangaTag(it.id, it.attributes.name["en"] ?: it.attributes.name.values.firstOrNull().orEmpty(), it.attributes.group.orEmpty()) }
            .filter { it.name.isNotBlank() }
    }

    suspend fun search(query: MangaQuery): List<Manga> {
        val q = query.withPrefs()
        return listCache.getOrLoad(q) {
            tracked(SourceKind.MangaDex, DETAIL_TIMEOUT_MS) { api.listManga(q).data.map { it.toDomain() } }
        }.also { list -> list.forEach { mangaCache.put(it.id, it) } }
    }

    /** Detail lookup: reuses anything already fetched by a list before hitting the network. */
    suspend fun manga(id: String): Manga {
        val extra = extraFor(id)
            // A list entry from another source is thin (no description or genres), so a detail visit always
            // loads the full title; each source caches it briefly itself.
            ?: return mangaCache.getOrLoad(id) { tracked(SourceKind.MangaDex, DETAIL_TIMEOUT_MS) { api.getManga(id).toDomain() } }
        val loaded = tracked(extra.kind, DETAIL_TIMEOUT_MS) { extra.manga(id) }
        if (extra.kind == SourceKind.Local) return loaded // always read fresh: importing more changes it
        // These sources have no rating filter of their own, so the 18+ setting is enforced on the title page.
        if (loaded.contentRating !in settings.allowedRatings()) throw ApiException.Source("Hidden by your 18+ setting")
        return loaded.also { mangaCache.put(id, it) }
    }

    // region Other sources: licensed and webtoon platforms MangaDex can't show

    /** Sources besides MangaDex, in display order. */
    val extraKinds: List<SourceKind> get() = extras.map { it.kind }

    /** Every source that is on, MangaDex first: what the Sources list and the search menu offer. */
    val sourceKinds: List<SourceKind> get() = listOf(SourceKind.MangaDex) + extraKinds

    suspend fun popularFrom(kind: SourceKind, limit: Int = 15): List<Manga> =
        remember(extras.first { it.kind == kind }.let { s -> tracked(kind, skipIfDown = true) { s.popular(limit) } })

    /** One genre (by name) of one other source, for tapping a tag on a title from that source. */
    suspend fun genreFrom(kind: SourceKind, genre: String, limit: Int = 40): List<Manga> =
        remember(extras.first { it.kind == kind }.let { s -> tracked(kind, skipIfDown = true) { s.byGenre(genre, limit) } })

    /** Page [page] (0-based) of one other source's popular, newest or one-genre feed: what endless-scroll screens load. */
    suspend fun extraPage(kind: SourceKind, feed: FeedKind, genre: String?, page: Int, limit: Int): List<Manga> =
        remember(
            extras.first { it.kind == kind }.let { s ->
                tracked(kind, skipIfDown = true) {
                    when (feed) {
                        FeedKind.Popular -> s.popularPage(page, limit)
                        FeedKind.Latest -> s.latestPage(page, limit)
                        FeedKind.Genre -> s.genrePage(genre.orEmpty(), page, limit)
                    }
                }
            },
        )

    suspend fun latestFrom(kind: SourceKind, limit: Int = 15): List<Manga> =
        remember(extras.first { it.kind == kind }.let { s -> tracked(kind, skipIfDown = true) { s.latest(limit) } })

    /**
     * Name matches from every other source at once, best first and interleaved so no single
     * source floods the list. A source that fails or times out simply contributes nothing.
     */
    suspend fun searchExtras(query: String, perSource: Int = 5, only: Set<SourceKind>? = null): List<Manga> {
        val results = coroutineScope {
            extras.filter { only == null || it.kind in only }
                .map { source -> async { quietly { tracked(source.kind, skipIfDown = true) { source.search(query, perSource) } } } }
                .awaitAll()
        }
        return remember(interleave(results))
    }

    /** One genre's popular titles from every other source, one list per source, so callers can mix them with their own. */
    suspend fun extraGenreLists(genre: String, perSource: Int = 8): List<List<Manga>> {
        val lists = coroutineScope {
            extras.map { source -> async { quietly { tracked(source.kind, skipIfDown = true) { source.byGenre(genre, perSource) } } } }.awaitAll()
        }
        lists.forEach { remember(it) }
        return lists
    }

    /** What the chosen sources are showing right now, mixed, for a source-scoped Explore with no search text. */
    suspend fun browseExtras(only: Set<SourceKind>, perSource: Int = 30): List<Manga> {
        val results = coroutineScope {
            extras.filter { it.kind in only }
                .map { source -> async { quietly { tracked(source.kind, skipIfDown = true) { source.popular(perSource) } } } }
                .awaitAll()
        }
        return remember(interleave(results))
    }

    /** The same title (exact name) in every other source, for "read it here instead". */
    suspend fun alternatives(manga: Manga): List<Manga> {
        if (manga.source == SourceKind.Local) return emptyList() // a file's name is not searched for on any site
        val wanted = normalizeTitle(manga.title)
        if (wanted.isEmpty()) return emptyList()
        // Opening a title asks every source about it; remember the answer so going back and forth is instant.
        return alternativesCache.getOrLoad(manga.id) { findAlternatives(manga, wanted) }
    }

    private suspend fun findAlternatives(manga: Manga, wanted: String): List<Manga> {
        val found = coroutineScope {
            val others = extras.filter { it.kind != manga.source }.map { source ->
                async { quietly { tracked(source.kind, skipIfDown = true) { source.search(manga.title, 5) } } }
            }
            val dex = if (manga.source == SourceKind.MangaDex) null else async {
                quietly { search(MangaQuery(limit = 5, title = manga.title)) }
            }
            (others + listOfNotNull(dex)).awaitAll()
        }
        return remember(found.flatten().filter { normalizeTitle(it.title) == wanted }.distinctBy { it.id })
    }

    /**
     * The same chapter number in every other source that carries [manga], for "try it on another source" when a
     * chapter won't load. A source that is down or lacks the chapter simply isn't listed.
     */
    suspend fun chapterElsewhere(manga: Manga, number: String): List<ChapterElsewhere> {
        val others = alternatives(manga)
        return coroutineScope {
            others.map { alt ->
                async {
                    try {
                        chapters(alt.id).firstOrNull { sameChapterNumber(it.number, number) }?.let { ChapterElsewhere(alt, it) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        null
                    }
                }
            }.awaitAll().filterNotNull()
        }
    }

    suspend fun resolvePages(chapterId: String, quality: ImageQuality): SourcePages =
        (extraFor(chapterId) ?: error("Not a chapter of another source: $chapterId")).let { s ->
            tracked(s.kind, LIST_TIMEOUT_MS) { s.pages(chapterId, quality) }
        }

    /** Titles like [manga]: by shared tags on MangaDex, by the source's own idea of similar elsewhere. */
    suspend fun similar(manga: Manga, limit: Int = 10): List<Manga> {
        extraFor(manga.id)?.let { s -> return remember(tracked(s.kind) { s.similar(manga, limit) }) }
        val tagIds = (manga.tags.filter { it.group == "genre" } + manga.tags.filterNot { it.group == "genre" })
            .filter { it.isMangaDexTag }
            .take(3).map { it.id }
        if (tagIds.isEmpty()) return emptyList()
        return search(MangaQuery(limit = limit + 2, order = MangaOrder.FollowedCount, includedTags = tagIds))
            .filter { it.id != manga.id }
            .take(limit)
    }

    /**
     * The source that owns [id], or null for MangaDex. A title or chapter from a source that is turned off
     * (saved in the library earlier, say) fails with a plain message instead of being sent to MangaDex.
     */
    private fun extraFor(id: String): ExtraSource? {
        val kind = sourceOf(id)
        if (kind == SourceKind.MangaDex) return null
        if (kind == SourceKind.Local) return local ?: throw ApiException.Source("Imported files can't be opened here")
        return extras.firstOrNull { it.kind == kind } ?: throw ApiException.Source("${kind.title} is turned off")
    }

    private fun remember(list: List<Manga>): List<Manga> = list.also { l -> l.forEach { mangaCache.put(it.id, it) } }

    private suspend fun quietly(block: suspend () -> List<Manga>): List<Manga> = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        emptyList() // one source being down must never break the others
    }

    // endregion

    /**
     * Every readable chapter of [mangaId] in the user's languages, newest first.
     * Several groups often upload the same chapter; we keep the most complete version of each.
     */
    suspend fun chapters(mangaId: String): List<Chapter> {
        val languages = settings.current.languages
        val ratings = settings.allowedRatings().map { it.api }
        // A title's chapters depend on the chosen languages and ratings, so both are part of the key.
        // Hiding a group changes what is listed, so the hidden groups are part of the key too.
        val blocked = settings.current.blockedGroups.map { it.lowercase() }.sorted()
        val key = "$mangaId|${languages.joinToString(",")}|${ratings.joinToString(",")}|${blocked.joinToString(",")}"
        extraFor(mangaId)?.let { extra ->
            if (extra.kind == SourceKind.Local) return extra.chapters(mangaId)
            return chapterCache.getOrLoad(mangaId) { tracked(extra.kind, LIST_TIMEOUT_MS) { extra.chapters(mangaId) } }
        }
        return chapterCache.getOrLoad(key) { withContext(workContext) {
            val all = mutableListOf<Chapter>()
            var offset = 0
            while (offset < MAX_CHAPTERS) {
                val page = api.mangaFeed(mangaId, offset, languages, ratings)
                all += page.data.map { it.toDomain(mangaId) }.filter { it.pages > 0 && !settings.isBlockedGroup(it.group) }
                offset += page.data.size
                if (page.data.isEmpty() || offset >= page.total) break
            }
            normalizeChapters(all)
        } }
    }

    /**
     * Where to download a MangaDex chapter's pages. The same chapter is asked about by the chapter preview, the reader and
     * the downloader, and `/at-home/server` is the most tightly limited call there is (40 a minute), so the answer is kept
     * for a few minutes and shared. [fresh] skips the kept one: a page failed, so the node may have gone bad.
     */
    suspend fun atHome(chapterId: String, fresh: Boolean = false): AtHomeDto {
        if (fresh) return api.atHome(chapterId).also { atHomeCache.put(chapterId, it) }
        return atHomeCache.getOrLoad(chapterId) { api.atHome(chapterId) }
    }

    /**
     * Recent chapters from the given titles, newest first, each tagged with its manga id.
     *
     * One feed request per title (the API has no multi-title chapter filter), run a few at a time; the
     * client's rate limiter paces them. A title that fails is skipped, but if every title fails the
     * network is down and the error is rethrown so the screen can say so.
     */
    suspend fun recentChapters(mangaIds: List<String>, perTitle: Int = 4): List<Chapter> {
        val ids = mangaIds.distinct().filter { settings.isVisible(it) }.take(MAX_UPDATE_TITLES)
        if (ids.isEmpty()) return emptyList()
        val languages = settings.current.languages
        val ratings = settings.allowedRatings().map { it.api }
        val gate = Semaphore(UPDATE_PARALLELISM)

        val results = coroutineScope {
            ids.map { id ->
                async {
                    gate.withPermit {
                        try {
                            val key = "$id|${languages.joinToString(",")}|${ratings.joinToString(",")}"
                            val cached = recentLock.withLock { recentCache.peek(key) }
                            if (cached != null) {
                                Result.success(cached)
                            } else {
                                val extra = extraFor(id)
                                val fresh = if (extra != null) {
                                    tracked(extra.kind, DETAIL_TIMEOUT_MS) { extra.recent(id, perTitle) }
                                } else {
                                    api.recentFeed(id, languages, ratings, perTitle).data.map { it.toDomain(id) }
                                        .filterNot { settings.isBlockedGroup(it.group) }
                                }
                                recentLock.withLock { recentCache.put(key, fresh) }
                                Result.success(fresh)
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Result.failure(e)
                        }
                    }
                }
            }.awaitAll()
        }
        if (results.all { it.isFailure }) throw results.first().exceptionOrNull() ?: IllegalStateException("No feed")
        return results
            .flatMap { it.getOrDefault(emptyList()) }
            // Other sources only learn a chapter's page count when it is opened.
            .filter { it.pages > 0 || sourceOf(it.id) != SourceKind.MangaDex }
            .sortedByDescending { it.publishedAt.orEmpty() }
    }

    /**
     * A random title from any source, for "Surprise me". Sources are tried in random order, so each one
     * is equally likely, and a source that is down or empty just hands over to the next.
     */
    suspend fun surprise(): Manga? {
        val kinds = (listOf(SourceKind.MangaDex) + extras.map { it.kind }).shuffled(random)
        for (kind in kinds) {
            val pick = try {
                if (kind == SourceKind.MangaDex) surpriseFromMangaDex() else surpriseFrom(extras.first { it.kind == kind })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (pick != null) return remember(listOf(pick)).first()
        }
        return null
    }

    private suspend fun surpriseFrom(source: ExtraSource): Manga? {
        val pool = tracked(source.kind) { source.popular(SURPRISE_POOL) + source.latest(SURPRISE_POOL) }.distinctBy { it.id }
        return pool.randomOrNull(random)
    }

    /** A random well-rated MangaDex title. Tries a few offsets before giving up. */
    private suspend fun surpriseFromMangaDex(): Manga? {
        repeat(3) {
            val page = search(
                MangaQuery(
                    limit = 1,
                    offset = random.nextInt(0, SURPRISE_SPAN),
                    order = MangaOrder.Rating,
                ),
            )
            page.firstOrNull()?.let { return it }
        }
        return null
    }

    /** One batched call for any number of titles (the API is built for it; per-title calls get throttled). */
    suspend fun statistics(ids: List<String>): Map<String, MangaStats> {
        val (dexIds, others) = ids.distinct().partition { sourceOf(it) == SourceKind.MangaDex }
        // Adult-only sources' titles are never sent to AniList: it has no scores for them, and it is a third party.
        // Imported files are never sent anywhere either: their names are the user's own.
        val otherIds = others.filterNot { sourceOf(it).noirOnly || sourceOf(it) == SourceKind.Local }
        // Other sources have no scores of their own: borrow AniList's, matched by title.
        val otherStats = if (otherIds.isEmpty()) emptyMap() else {
            val titles = otherIds.mapNotNull { id -> mangaCache.peek(id)?.let { id to it.title } }.toMap()
            try {
                scores.forTitles(titles)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyMap()
            }
        }
        return otherStats + dexStatistics(dexIds)
    }

    private suspend fun dexStatistics(ids: List<String>): Map<String, MangaStats> {
        val unique = ids.distinct()
        if (unique.isEmpty()) return emptyMap()
        // The endpoint takes at most 100 ids per request; Home can easily show more.
        unique.filter { statsCache.peek(it) == null }.chunked(STATS_CHUNK).forEach { chunk ->
            api.statistics(chunk).statistics.forEach { (id, dto) -> statsCache.put(id, dto.toDomain()) }
        }
        return unique.mapNotNull { id -> statsCache.peek(id)?.let { id to it } }.toMap()
    }

    private suspend fun browse(order: MangaOrder, limit: Int): List<Manga> =
        search(MangaQuery(limit = limit, order = order))

    private fun MangaQuery.withPrefs(): MangaQuery {
        val allowed = settings.allowedRatings().map { it.api }
        // A filter can only narrow the user's rating allowance, never widen it.
        val ratings = contentRatings.filter { it in allowed }.ifEmpty { allowed }
        return copy(
            // Other sources' genres aren't MangaDex tags; MangaDex would reject them.
            includedTags = includedTags.filter { sourceOf(it) == SourceKind.MangaDex },
            excludedTags = excludedTags.filter { sourceOf(it) == SourceKind.MangaDex },
            contentRatings = ratings,
            translatedLanguages = if (translatedLanguages.isEmpty()) settings.current.languages else translatedLanguages,
        )
    }

    private companion object {
        const val MAX_CHAPTERS = 3_000

        /** Browse and search calls: a source slower than this is skipped so the rest show up now. */
        const val BROWSE_TIMEOUT_MS = 8_000L
        const val DETAIL_TIMEOUT_MS = 15_000L

        /** Chapter lists and page lists can be big (WeebCentral's is ~2 MB). */
        const val LIST_TIMEOUT_MS = 25_000L
        const val SURPRISE_POOL = 60
        const val STATS_CHUNK = 100

        /** How deep into the top-rated list "Surprise me" can land (API offset cap is 10k). */
        const val SURPRISE_SPAN = 2_000

        /** Updates looks at this many shelf titles; more would take minutes at the API's polite rate. */
        const val MAX_UPDATE_TITLES = 60
        const val UPDATE_PARALLELISM = 4
    }
}

/** Which feed of a source [MangaRepository.extraPage] reads. */
enum class FeedKind { Popular, Latest, Genre }

/** A chapter found in another source: which title it belongs to there and the chapter itself. */
data class ChapterElsewhere(val manga: Manga, val chapter: Chapter)

/** "12", "012" and "12.0" are the same chapter; anything unparseable never matches. */
internal fun sameChapterNumber(a: String?, b: String?): Boolean {
    val x = a?.toDoubleOrNull() ?: return false
    val y = b?.toDoubleOrNull() ?: return false
    return x == y
}

/** Round-robin merge: first of each list, then second of each, ... (keeps every list's own order). */
internal fun <T> interleave(lists: List<List<T>>): List<T> {
    val longest = lists.maxOfOrNull { it.size } ?: return emptyList()
    return (0 until longest).flatMap { i -> lists.mapNotNull { it.getOrNull(i) } }
}

/** De-duplicates same-numbered uploads (keeping the longest) and sorts newest chapter first. */
internal fun normalizeChapters(chapters: List<Chapter>): List<Chapter> {
    val numbered = chapters.filter { it.number != null }
        .groupBy { it.volume to it.number }
        .values
        .map { versions -> versions.maxBy { it.pages } }
    val extras = chapters.filter { it.number == null }
    return numbered.sortedByDescending { it.number?.toDoubleOrNull() ?: Double.NEGATIVE_INFINITY } + extras
}
