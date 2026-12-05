package app.thraize.nori.feature.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.thraize.nori.data.ChapterElsewhere
import app.thraize.nori.data.ImageQuality
import app.thraize.nori.data.pages.ChapterSession
import app.thraize.nori.data.pages.PageFetcher
import app.thraize.nori.data.pages.ReaderCache
import app.thraize.nori.data.pages.pageFileName
import app.thraize.nori.data.Cadence
import app.thraize.nori.data.cadenceOf
import app.thraize.nori.data.today
import app.thraize.nori.data.Recommendation
import app.thraize.nori.data.Recommender
import app.thraize.nori.data.LibraryStore
import app.thraize.nori.data.chapterBase
import app.thraize.nori.data.MangaProgress
import app.thraize.nori.data.MangaRepository
import app.thraize.nori.data.ProgressStore
import app.thraize.nori.data.RecentStore
import app.thraize.nori.data.Settings
import app.thraize.nori.data.downloads.DownloadManager
import app.thraize.nori.data.downloads.DownloadProgress
import app.thraize.nori.data.downloads.DownloadState
import app.thraize.nori.data.downloads.SavedManga
import app.thraize.nori.domain.Chapter
import app.thraize.nori.domain.Manga
import app.thraize.nori.domain.MangaStatus
import app.thraize.nori.domain.MangaStats
import app.thraize.nori.domain.SourceKind
import app.thraize.nori.domain.source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okio.FileSystem

sealed interface DlStatus {
    data object None : DlStatus
    data object Queued : DlStatus
    data class Active(val done: Int, val total: Int) : DlStatus
    data object Done : DlStatus
    data object Failed : DlStatus
    data object Paused : DlStatus
}

/**
 * One line of the chapter list. With "merge chapters" on, [chapter] is the whole-number chapter (21) and [parts] are the
 * decimal ones folded into it (21.1, 21.5); [status] and [read] then cover all of them.
 */
data class ChapterRow(
    val chapter: Chapter,
    val status: DlStatus,
    val read: Boolean,
    val parts: List<Chapter> = emptyList(),
    /** The merged parts as rows of their own (their own save state and read mark), for "Show parts". */
    val partRows: List<ChapterRow> = emptyList(),
) {
    val all: List<Chapter> get() = listOf(chapter) + parts
}

data class Resume(val chapterId: String, val label: String, val continuing: Boolean)

/** What another source has of this title: how many chapters, and when the newest came out (null while looking). */
data class SourceAvailability(val chapters: Int?, val newestAt: String?, val failed: Boolean = false)

data class DetailUi(
    /** Per title id (this one and each alternative): filled in when the source menu is opened. */
    val availability: Map<String, SourceAvailability> = emptyMap(),
    val manga: Manga? = null,
    val stats: MangaStats? = null,
    val rows: List<ChapterRow> = emptyList(),
    val loadingChapters: Boolean = true,
    /** Nothing to show at all: not on the network and never saved. */
    val error: Boolean = false,
    /** The chapter list is the saved copy because MangaDex couldn't be reached. */
    val offline: Boolean = false,
    val descending: Boolean = true,
    val inLibrary: Boolean = false,
    val resume: Resume? = null,
    val savedCount: Int = 0,
    /** Chapter languages the reader asked for (the first is shown in the header). */
    val languages: List<String> = listOf("en"),
    /** Titles sharing this story's tags, for the "More like this" rail. */
    val similar: List<Manga> = emptyList(),
    /** The same title in other sources, offered when this one has nothing to read (licensed titles). */
    val alternatives: List<Manga> = emptyList(),
    /** The other sources have been searched for this title (it is done when the source menu is first opened). */
    val alternativesLoaded: Boolean = false,
    /** Another source is turned on, so there is something to look in (the switcher button is shown for it). */
    val otherSourcesExist: Boolean = false,
    /** "People also read" from AniList: null until it has been asked for (it costs two requests, so it waits for a tap). */
    val recommendations: List<Recommendation>? = null,
    val loadingRecommendations: Boolean = false,
    /** AniList has nothing to say about titles from adult-only sources, so nothing is offered for them. */
    val recommendationsAvailable: Boolean = false,
    /** How often new chapters come out and when the next is likely, from the chapters' own dates (null when unknown or finished). */
    val cadence: Cadence? = null,
)

class DetailViewModel(
    private val mangaId: String,
    private val repository: MangaRepository,
    private val downloads: DownloadManager,
    private val progressStore: ProgressStore,
    private val library: LibraryStore,
    private val settings: Settings,
    private val recent: RecentStore,
    private val cache: ReaderCache,
    private val fetcher: PageFetcher,
    private val fs: FileSystem,
    private val recommender: Recommender,
) : ViewModel() {

    private data class Remote(
        val manga: Manga? = null,
        val stats: MangaStats? = null,
        val chapters: List<Chapter> = emptyList(),
        val loading: Boolean = true,
        val error: Boolean = false,
        val offline: Boolean = false,
        val similar: List<Manga> = emptyList(),
        val alternatives: List<Manga> = emptyList(),
        val alternativesLoaded: Boolean = false,
        val lookingAlternatives: Boolean = false,
        val recommendations: List<Recommendation>? = null,
        val loadingRecommendations: Boolean = false,
        val availability: Map<String, SourceAvailability> = emptyMap(),
    )

    private data class Local(
        val saved: SavedManga?,
        val progress: Map<String, DownloadProgress>,
        val reading: MangaProgress?,
        val inLibrary: Boolean,
    )

    private val remote = MutableStateFlow(Remote())
    private val descending = MutableStateFlow(true)

    private val local = combine(
        downloads.saved, downloads.progress, progressStore.progress, library.items,
    ) { saved, progress, reading, items ->
        Local(saved[mangaId], progress, reading[mangaId], items.any { it.id == mangaId })
    }

    val state: StateFlow<DetailUi> = combine(remote, descending, local, settings.data) { r, desc, l, prefs ->
        val ordered = if (desc) r.chapters else r.chapters.asReversed()
        val readIds = l.reading?.readChapterIds.orEmpty()
        val savedById = l.saved?.chapters?.associateBy { it.chapter.id }.orEmpty()
        fun statusOf(id: String): DlStatus = when (savedById[id]?.state) {
            null -> DlStatus.None
            DownloadState.Queued -> DlStatus.Queued
            DownloadState.Downloading -> l.progress[id]?.let { DlStatus.Active(it.done, it.total) } ?: DlStatus.Queued
            DownloadState.Done -> DlStatus.Done
            DownloadState.Failed -> DlStatus.Failed
            DownloadState.Paused -> DlStatus.Paused
        }
        // Merging folds 21.1, 21.5 ... into 21: one line per whole number, standing where its first member stood.
        val groups: List<List<Chapter>> = if (!prefs.mergeChapters) {
            ordered.map { listOf(it) }
        } else {
            val byBase = LinkedHashMap<String, MutableList<Chapter>>()
            ordered.forEach { ch -> byBase.getOrPut(chapterBase(ch.number) ?: "id:${ch.id}") { mutableListOf() } += ch }
            byBase.values.toList()
        }
        val rows = groups.map { members ->
            val sorted = members.sortedBy { it.number?.toDoubleOrNull() ?: Double.MAX_VALUE }
            val statuses = members.map { statusOf(it.id) }
            val status = when {
                statuses.all { it == DlStatus.Done } -> DlStatus.Done
                statuses.any { it is DlStatus.Active } ->
                    statuses.filterIsInstance<DlStatus.Active>().let { a -> DlStatus.Active(a.sumOf { it.done }, a.sumOf { it.total }) }
                statuses.any { it == DlStatus.Queued } -> DlStatus.Queued
                statuses.any { it == DlStatus.Failed } -> DlStatus.Failed
                statuses.any { it == DlStatus.Paused } -> DlStatus.Paused
                else -> DlStatus.None
            }
            val parts = sorted.drop(1)
            ChapterRow(
                sorted.first(), status, members.all { it.id in readIds }, parts,
                partRows = parts.map { ChapterRow(it, statusOf(it.id), it.id in readIds) },
            )
        }
        DetailUi(
            manga = r.manga,
            stats = r.stats,
            rows = rows,
            loadingChapters = r.loading,
            error = r.error,
            offline = r.offline,
            descending = desc,
            inLibrary = l.inLibrary,
            resume = resumeTarget(r.chapters, l.reading),
            savedCount = rows.count { it.status == DlStatus.Done },
            languages = prefs.languages,
            similar = r.similar,
            alternatives = r.alternatives,
            alternativesLoaded = r.alternativesLoaded,
            recommendations = r.recommendations,
            loadingRecommendations = r.loadingRecommendations,
            recommendationsAvailable = r.manga?.let { !it.source.noirOnly } == true,
            cadence = r.manga?.takeIf { it.status != MangaStatus.Completed && it.status != MangaStatus.Cancelled }
                ?.let { cadenceOf(r.chapters.map { c -> c.publishedAt }, today()) },
            otherSourcesExist = r.manga?.let { m -> repository.sourceKinds.any { it != m.source } } == true,
            availability = r.availability,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DetailUi())

    init {
        load()
    }

    /** Pull to refresh: forget what is remembered about this title, then load it (and its chapters) again. */
    fun refresh() {
        repository.forgetCaches()
        load()
    }

    /** Hides a scanlation group everywhere, then lists this title's chapters again without it. */
    fun blockGroup(group: String) {
        settings.update { it.copy(blockedGroups = it.blockedGroups + group) }
        load()
    }

    fun load() {
        viewModelScope.launch {
            remote.update { it.copy(loading = true, error = false) }
            val saved = downloads.saved.value[mangaId]
            val manga = try {
                repository.manga(mangaId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                saved?.manga
            }
            if (manga == null) {
                remote.update { it.copy(loading = false, error = true) }
                return@launch
            }
            remote.update { it.copy(manga = manga) }
            if (!settings.isIncognito(manga.id)) recent.push(manga) // "Recently viewed" on Home

            launch {
                val stats = runCatching { repository.statistics(listOf(mangaId))[mangaId] }.getOrNull()
                remote.update { it.copy(stats = stats) }
            }

            launch {
                val similar = runCatching { repository.similar(manga) }.getOrNull().orEmpty()
                remote.update { it.copy(similar = similar) }
            }

            try {
                val chapters = repository.chapters(mangaId)
                remote.update { it.copy(chapters = chapters, loading = false, offline = false) }
                // Nothing to read here (usually a licensed title): look for the same title in the other sources now.
                // Otherwise that search (one request to every other source) waits until the source menu is opened.
                if (chapters.isEmpty()) launch { findAlternatives() }

            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                println("Nori: chapter list for $mangaId failed: $e")
                // Fall back to what's on the device so saved chapters stay readable offline.
                val savedChapters = downloads.saved.value[mangaId]?.chapters
                    ?.filter { it.state == DownloadState.Done }?.map { it.chapter }.orEmpty()
                remote.update { it.copy(chapters = savedChapters, loading = false, offline = true) }
                if (savedChapters.isEmpty()) launch { findAlternatives() }
            }
        }
    }

    /**
     * Looks for the same title in the other sources, once: it costs a search on every one of them, so it runs when it is
     * wanted (the source menu opens, or this title has nothing to read), not for every title that is merely opened.
     * Then fills in each source's chapter count for the menu.
     */
    suspend fun findAlternatives() {
        val r = remote.value
        val manga = r.manga ?: return
        if (r.alternativesLoaded) {
            loadAvailability()
            return
        }
        if (r.lookingAlternatives) return
        remote.update { it.copy(lookingAlternatives = true) }
        val found = try {
            repository.alternatives(manga)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
        remote.update { it.copy(alternatives = found, alternativesLoaded = true, lookingAlternatives = false) }
        loadAvailability()
    }

    /** Asks AniList what readers of this title also liked (once; the answer stays until the page is left). */
    fun loadRecommendations() {
        val r = remote.value
        val manga = r.manga ?: return
        if (r.recommendations != null || r.loadingRecommendations || manga.source.noirOnly || manga.source == SourceKind.Local) return
        remote.update { it.copy(loadingRecommendations = true) }
        viewModelScope.launch {
            val found = try {
                recommender.forTitle(manga.title, allowAdult = settings.current.matureEnabled)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
            remote.update { it.copy(recommendations = found, loadingRecommendations = false) }
        }
    }

    /** The source menu was opened: search the other sources now (once) and show what each has. */
    fun openSourceMenu() {
        viewModelScope.launch { findAlternatives() }
    }

    /**
     * The "where to read" detail for the source menu: each source's chapter count and newest chapter date. Looked up
     * when the menu opens (not before: it asks every other source for its full chapter list), one source at a time
     * so a slow one never holds up the rest.
     */
    fun loadAvailability() {
        val r = remote.value
        val here = r.manga ?: return
        remote.update {
            it.copy(availability = it.availability + (here.id to SourceAvailability(r.chapters.size, r.chapters.maxOfOrNull { c -> c.publishedAt.orEmpty() }?.ifEmpty { null })))
        }
        r.alternatives.filter { it.id !in r.availability }.forEach { alt ->
            viewModelScope.launch {
                val found = try {
                    val chapters = repository.chapters(alt.id)
                    SourceAvailability(chapters.size, chapters.maxOfOrNull { it.publishedAt.orEmpty() }?.ifEmpty { null })
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    SourceAvailability(null, null, failed = true)
                }
                remote.update { it.copy(availability = it.availability + (alt.id to found)) }
            }
        }
    }

    fun toggleSort() = descending.update { !it }

    /** Marks the chosen chapters read (or unread) without opening them. */
    fun markRead(ids: Set<String>, read: Boolean) {
        val chapters = remote.value.chapters.filter { it.id in expand(ids) }
        if (chapters.isEmpty()) return
        if (read) {
            val newest = chapters.first() // the list is newest first
            progressStore.markRead(mangaId, chapters.map { it.id }.toSet(), newest.id, newest.label)
        } else {
            progressStore.markUnread(mangaId, chapters.map { it.id }.toSet())
        }
    }

    /** Everything from the first chapter up to and including [chapterId] counts as read: for jumping into a series partway. */
    fun readUpTo(chapterId: String) {
        val newestFirst = remote.value.chapters
        val from = newestFirst.indexOfFirst { it.id == chapterId }
        if (from < 0) return
        val older = newestFirst.drop(from)
        progressStore.markRead(mangaId, older.map { it.id }.toSet(), chapterId, older.first().label)
    }

    /** "Start over": reopening the chapter begins at page 1 instead of where you left off. */
    fun startOver(chapter: Chapter) {
        progressStore.record(mangaId = mangaId, chapterId = chapter.id, chapterLabel = chapter.label, page = 0, finished = false)
    }

    /** Everything up to and including this line (all of its merged parts too) counts as read. */
    fun readUpTo(row: ChapterRow) {
        val last = row.all.maxByOrNull { it.number?.toDoubleOrNull() ?: -1.0 } ?: return
        readUpTo(last.id)
    }

    /** Saves this line and the next ones (newer chapters), [count] lines in all. */
    fun saveFrom(row: ChapterRow, count: Int) {
        val rows = state.value.rows
        val ascending = if (state.value.descending) rows.asReversed() else rows
        val from = ascending.indexOfFirst { it.chapter.id == row.chapter.id }
        if (from < 0) return
        enqueue(ascending.drop(from).take(count).flatMap { it.all })
    }

    /**
     * The first page of [chapter] as a local file, for the preview in the chapter menu: the saved copy when there is one,
     * else page 1 fetched in the smaller data-saver quality. It lands in the reader's cache, so opening the chapter next
     * reuses it. Null when the chapter can't be reached.
     */
    suspend fun previewOf(chapter: Chapter): String? {
        downloads.pagePaths(mangaId, chapter.id)?.firstOrNull()?.let { return it.toString() }
        return try {
            val session = ChapterSession(chapter.id, repository, fetcher, ImageQuality.DataSaver)
            val name = session.pageNames().firstOrNull() ?: return null
            val target = cache.chapterDir(chapter.id) / pageFileName(0, name)
            if (!fs.exists(target)) session.fetch(0, target)
            target.toString()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    /** The same chapter number on the other sources that carry this title (empty when it has no number or none has it). */
    suspend fun elsewhere(chapter: Chapter): List<ChapterElsewhere> {
        val manga = remote.value.manga ?: return emptyList()
        val number = chapter.number ?: return emptyList()
        return try {
            repository.chapterElsewhere(manga, number)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** Switch the chapter language for this title and fetch the matching chapters again. Empty = all. */
    fun selectLanguage(code: String) {
        val target = if (code.isEmpty()) emptyList() else listOf(code)
        if (settings.current.languages == target) return
        settings.update { it.copy(languages = target) }
        load()
    }

    fun toggleLibrary() {
        remote.value.manga?.let(library::toggle)
    }

    // region Downloads

    /** A line of the list stands for its merged parts too: saving, removing and marking read apply to all of them. */
    private fun expand(ids: Set<String>): Set<String> =
        ids + state.value.rows.filter { it.chapter.id in ids }.flatMap { row -> row.parts.map { it.id } }

    fun download(row: ChapterRow) = enqueue(row.all)

    fun removeDownload(row: ChapterRow) = downloads.remove(mangaId, row.all.map { it.id }.toSet())

    fun retryDownloads() = downloads.resumeAll()

    fun saveAll() = enqueue(state.value.rows.flatMap { it.all })

    fun saveUnread() = enqueue(state.value.rows.filterNot { it.read }.flatMap { it.all })

    /** The next [count] chapters starting from where the reader left off (or from chapter 1). */
    fun saveNext(count: Int) {
        val ascending = state.value.rows.asReversed()
        val lastRead = progressStore.progress.value[mangaId]?.lastChapterId
        val from = ascending.indexOfFirst { row -> row.all.any { it.id == lastRead } }.coerceAtLeast(0)
        enqueue(ascending.drop(from).filter { row -> row.all.any { needsDownload(it.id) } }.take(count).flatMap { it.all })
    }

    fun removeAllDownloads() = downloads.removeManga(mangaId)

    /** Save an arbitrary hand-picked set of chapters. */
    fun downloadMany(ids: Set<String>) = enqueue(state.value.rows.filter { it.chapter.id in ids }.flatMap { it.all })

    /** Delete the saved copies of the given chapters (also cancels any still queued). */
    fun removeMany(ids: Set<String>) {
        val actionable = state.value.rows
            .filter { it.chapter.id in ids && it.status != DlStatus.None }
            .flatMap { row -> row.all.map { it.id } }
            .toSet()
        if (actionable.isNotEmpty()) downloads.remove(mangaId, actionable)
    }

    private fun needsDownload(chapterId: String): Boolean {
        val state = downloads.saved.value[mangaId]?.chapters?.firstOrNull { it.chapter.id == chapterId }?.state
        return state == null || state == DownloadState.Failed || state == DownloadState.Paused
    }

    private fun enqueue(chapters: List<Chapter>) {
        val manga = remote.value.manga ?: return
        // Never re-queue what is already saved or in flight.
        val chosen = chapters.filter { needsDownload(it.id) }
        if (chosen.isNotEmpty()) downloads.enqueue(manga, chosen)
    }

    // endregion

    private fun resumeTarget(chaptersDesc: List<Chapter>, reading: MangaProgress?): Resume? {
        if (chaptersDesc.isEmpty()) return null
        if (reading != null) {
            val ascending = chaptersDesc.asReversed()
            val idx = ascending.indexOfFirst { it.id == reading.lastChapterId }
            val finished = reading.lastChapterId in reading.readChapterIds
            if (finished && idx >= 0 && idx < ascending.lastIndex) {
                val next = ascending[idx + 1]
                return Resume(next.id, next.label, continuing = false)
            }
            if (idx >= 0) return Resume(reading.lastChapterId, reading.lastChapterLabel, continuing = true)
        }
        val first = chaptersDesc.last()
        return Resume(first.id, first.label, continuing = false)
    }
}
