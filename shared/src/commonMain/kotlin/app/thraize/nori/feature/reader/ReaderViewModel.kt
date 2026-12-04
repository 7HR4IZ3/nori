package app.thraize.nori.feature.reader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.thraize.nori.core.media.MediaSaver
import app.thraize.nori.data.Bookmark
import app.thraize.nori.data.BookmarkStore
import app.thraize.nori.data.MangaRepository
import app.thraize.nori.data.downloads.DownloadState
import app.thraize.nori.data.ProgressStore
import app.thraize.nori.data.TitlePrefsStore
import app.thraize.nori.data.withTitlePrefs
import app.thraize.nori.data.Settings
import app.thraize.nori.data.SettingsData
import app.thraize.nori.data.downloads.DownloadManager
import app.thraize.nori.data.pages.ChapterSession
import app.thraize.nori.data.pages.ImageSize
import app.thraize.nori.data.pages.ImageSizes
import app.thraize.nori.data.pages.PageFetcher
import app.thraize.nori.data.pages.ReaderCache
import app.thraize.nori.data.pages.pageFileName
import app.thraize.nori.domain.Chapter
import app.thraize.nori.domain.Manga
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import app.thraize.nori.domain.SourceKind
import app.thraize.nori.domain.source
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okio.FileSystem

sealed interface PageState {
    data object Loading : PageState
    data class Ready(val path: String) : PageState
    data object Failed : PageState
}

data class ReaderUi(
    val chapter: Chapter? = null,
    val pages: List<PageState> = emptyList(),
    val loading: Boolean = true,
    val error: Boolean = false,
    val previous: Chapter? = null,
    val next: Chapter? = null,
    /** Page to open on (resuming), 0 otherwise. */
    val startPage: Int = 0,
    /** True when reading from files saved on this device. */
    val fromDevice: Boolean = false,
    val settings: SettingsData = SettingsData(),
    /** Tallest page seen so far, as height / width (0 until a page has been measured). */
    val maxAspect: Float = 0f,
    /** Each measured page's height / width, so page turns can lift just the image. */
    val pageAspects: Map<Int, Float> = emptyMap(),
    /** Each measured page's size in pixels, so very tall strips can be shown in bands. */
    val pagePx: Map<Int, ImageSize> = emptyMap(),
    /** Pages of this chapter the user bookmarked. */
    val bookmarkedPages: Set<Int> = emptySet(),
    /** Whether this chapter is saved / being saved for offline reading (null = not saved). */
    val chapterDownload: DownloadState? = null,
    /** 0..1 while this chapter downloads. */
    val chapterProgress: Float? = null,
    /** The title is tagged "Long Strip": a webtoon, so pages are tall by design. */
    val longStripTag: Boolean = false,
    /** When this chapter won't load: the same chapter in other sources, found in the background. */
    val fallbacks: List<Fallback> = emptyList(),
)

/** "Try it on another source": which source, and where the same chapter lives there. */
data class Fallback(val source: SourceKind, val mangaId: String, val chapterId: String)

class ReaderViewModel(
    private val mangaId: String,
    private val chapterId: String,
    /** Open on this page (e.g. from a bookmark) instead of where reading left off. */
    private val startPageOverride: Int?,
    private val repository: MangaRepository,
    private val downloads: DownloadManager,
    private val cache: ReaderCache,
    private val fetcher: PageFetcher,
    private val progress: ProgressStore,
    private val settings: Settings,
    private val fs: FileSystem,
    private val bookmarks: BookmarkStore,
    private val mediaSaver: MediaSaver,
    private val titlePrefs: TitlePrefsStore,
) : ViewModel() {

    private val core = MutableStateFlow(ReaderUi())

    /** The global settings with this title's own reader choices (mode, direction, spreads) laid over them. */
    private val effectiveSettings = combine(settings.data, titlePrefs.prefs) { s, prefs -> s.withTitlePrefs(prefs[mangaId]) }

    val state: StateFlow<ReaderUi> = combine(
        core, effectiveSettings, bookmarks.items, downloads.saved, downloads.progress,
    ) { ui, s, marks, saved, progress ->
        ui.copy(
            settings = s,
            bookmarkedPages = marks.filter { it.chapterId == chapterId }.mapTo(HashSet()) { it.page },
            chapterDownload = saved[mangaId]?.chapters?.firstOrNull { it.chapter.id == chapterId }?.state,
            chapterProgress = progress[chapterId]?.let { it.done.toFloat() / it.total.coerceAtLeast(1) },
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ReaderUi())

    /** Short confirmations ("Page saved", …) for the reader to show briefly. */
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 4)

    private var manga: Manga? = null

    private var longStrip = false
    private var session: ChapterSession? = null
    private var names: List<String> = emptyList()
    private val requested = mutableSetOf<Int>()
    private val gate = Semaphore(PARALLEL_FETCHES)

    init {
        open()
    }

    fun open() {
        viewModelScope.launch {
            core.update { it.copy(loading = true, error = false) }
            val saved = downloads.saved.value[mangaId]
            val descending = try {
                repository.chapters(mangaId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                saved?.doneChapters?.map { it.chapter }.orEmpty()
            }
            val ascending = descending.asReversed()
            val index = ascending.indexOfFirst { it.id == chapterId }
            val chapter = ascending.getOrNull(index) ?: saved?.chapters?.firstOrNull { it.chapter.id == chapterId }?.chapter
            val previous = ascending.getOrNull(index - 1)?.takeIf { index > 0 }
            val next = ascending.getOrNull(index + 1)?.takeIf { index >= 0 }

            val local = downloads.pagePaths(mangaId, chapterId)
            if (local != null) {
                val pages = local.map { PageState.Ready(it.toString()) }
                val sizes = withContext(Dispatchers.IO) {
                    local.mapIndexedNotNull { i, path -> ImageSizes.read(fs, path)?.let { i to it } }.toMap()
                }
                val aspects = sizes.mapValues { it.value.aspect }
                core.value = ReaderUi(
                    chapter = chapter, pages = pages, loading = false, previous = previous, next = next,
                    startPage = resumePage(pages.size), fromDevice = true,
                    maxAspect = aspects.values.maxOrNull() ?: 0f, pageAspects = aspects, pagePx = sizes, longStripTag = longStrip,
                )
                loadManga(saved?.manga)
                return@launch
            }

            try {
                val s = ChapterSession(chapterId, repository, fetcher, settings.current.readerQuality)
                session = s
                names = s.pageNames()
                if (names.isEmpty()) throw IllegalStateException("Chapter has no pages")
                core.value = ReaderUi(
                    chapter = chapter, pages = names.map { PageState.Loading }, loading = false,
                    previous = previous, next = next, startPage = resumePage(names.size), longStripTag = longStrip,
                )
                loadManga(saved?.manga)
                onPageVisible(core.value.startPage)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                core.update { it.copy(loading = false, error = true, chapter = chapter, previous = previous, next = next) }
                findFallbacks(chapter, saved?.manga)
            }
        }
    }

    /** The chapter won't load here: look for the same chapter number in the other sources, without blocking the retry. */
    private fun findFallbacks(chapter: Chapter?, savedManga: Manga?) {
        viewModelScope.launch {
            val title = try {
                repository.manga(mangaId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                savedManga
            } ?: return@launch
            // The chapter list may be what failed, so fall back to the label progress remembers ("Ch. 12").
            val number = chapter?.number
                ?: progress.progress.value[mangaId]?.takeIf { it.lastChapterId == chapterId }?.lastChapterLabel
                    ?.let { Regex("""\d+(?:\.\d+)?""").find(it)?.value }
                ?: return@launch
            val found = try {
                repository.chapterElsewhere(title, number)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
            core.update { it.copy(fallbacks = found.map { f -> Fallback(f.manga.source, f.manga.id, f.chapter.id) }) }
        }
    }

    /** Called as the reader moves: records progress and keeps the next pages coming. */
    fun onPageVisible(index: Int) {
        val ui = core.value
        val total = ui.pages.size
        if (total == 0) return
        val page = index.coerceIn(0, total - 1)
        progress.record(
            mangaId = mangaId,
            chapterId = chapterId,
            chapterLabel = ui.chapter?.label ?: "Chapter",
            page = page,
            finished = page >= total - 1,
        )
        if (session != null) {
            for (i in (page - 1)..(page + PREFETCH_AHEAD)) schedule(i)
        }
    }

    fun retryPage(index: Int) {
        requested.remove(index)
        setPage(index, PageState.Loading)
        schedule(index)
    }

    /**
     * Reader options changed from the reader's panel. How this title is read (mode, direction, spreads) is remembered
     * for this title only, so a manhwa can stay in Scroll while a manga stays in right-to-left Flip; everything else
     * (theme, quality, motion...) is a global setting as before.
     */
    fun updateSettings(transform: (SettingsData) -> SettingsData) {
        val before = state.value.settings
        val after = transform(before)
        titlePrefs.update(mangaId) { p ->
            p.copy(
                mode = after.readerMode.takeIf { it != before.readerMode } ?: p.mode,
                direction = after.readingDirection.takeIf { it != before.readingDirection } ?: p.direction,
                spread = after.spreadMode.takeIf { it != before.spreadMode } ?: p.spread,
                axis = after.spreadAxis.takeIf { it != before.spreadAxis } ?: p.axis,
                pairStart = after.pairStart.takeIf { it != before.pairStart } ?: p.pairStart,
            )
        }
        settings.update { g ->
            transform(g).copy(
                readerMode = g.readerMode,
                readingDirection = g.readingDirection,
                spreadMode = g.spreadMode,
                spreadAxis = g.spreadAxis,
                pairStart = g.pairStart,
            )
        }
    }

    private fun schedule(index: Int) {
        val s = session ?: return
        if (index !in names.indices || !requested.add(index)) return
        viewModelScope.launch {
            val target = cache.chapterDir(chapterId) / pageFileName(index, names[index])
            val ok = try {
                gate.withPermit { if (!fs.exists(target)) s.fetch(index, target) }
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                false
            }
            // Measure first: the slot a page reserves in the scroll reader comes from this, so it must be
            // known by the time the page appears (otherwise the page resizes under your finger).
            if (ok) measure(index, target)
            setPage(index, if (ok) PageState.Ready(target.toString()) else PageState.Failed)
        }
    }

    /** Remember the tallest page, so the reader only offers page-turn modes when pages fit a screen. */
    private suspend fun measure(index: Int, path: okio.Path) {
        val size = withContext(Dispatchers.IO) { ImageSizes.read(fs, path) } ?: return
        core.update { ui ->
            ui.copy(
                maxAspect = maxOf(ui.maxAspect, size.aspect),
                pageAspects = ui.pageAspects + (index to size.aspect),
                pagePx = ui.pagePx + (index to size),
            )
        }
    }

    /**
     * The title's details: needed to bookmark pages and save chapters, and its tags tell us early when it's
     * a webtoon ("Long Strip"), long before every page has loaded.
     */
    private fun loadManga(saved: Manga?) {
        viewModelScope.launch {
            val m = saved ?: runCatching { repository.manga(mangaId) }.getOrNull() ?: return@launch
            manga = m
            if (m.tags.any { it.id == LONG_STRIP_TAG_ID || it.name.equals("Long Strip", ignoreCase = true) }) {
                longStrip = true
                core.update { it.copy(longStripTag = true) }
            }
        }
    }

    // region Page actions

    fun toggleBookmark(page: Int) {
        val chapter = core.value.chapter
        val added = bookmarks.toggle(
            Bookmark(
                mangaId = mangaId,
                mangaTitle = manga?.title.orEmpty(),
                coverFile = manga?.coverFile,
                chapterId = chapterId,
                chapterLabel = chapter?.label ?: "Chapter",
                page = page,
            ),
        )
        messages.tryEmit(if (added) "Page bookmarked" else "Bookmark removed")
    }

    fun downloadChapter() {
        val m = manga
        val chapter = core.value.chapter
        if (m == null || chapter == null) {
            messages.tryEmit("Can't save this chapter right now")
            return
        }
        downloads.enqueue(m, listOf(chapter))
        messages.tryEmit("Saving chapter")
    }

    /** Copies the page image into Photos / Gallery. */
    fun savePage(page: Int) {
        val ready = core.value.pages.getOrNull(page) as? PageState.Ready
        if (ready == null) {
            messages.tryEmit("This page is still loading")
            return
        }
        viewModelScope.launch {
            val title = (manga?.title ?: "Nori").replace(Regex("[^A-Za-z0-9]+"), "-").trim('-').take(40)
            val ext = ready.path.substringAfterLast('.', "jpg")
            val name = "$title-${core.value.chapter?.number ?: "ch"}-p${page + 1}.$ext"
            val ok = mediaSaver.saveImage(ready.path, name)
            messages.tryEmit(if (ok) "Page saved to your photos" else "Couldn't save the page")
        }
    }

    // endregion

    private fun setPage(index: Int, state: PageState) {
        core.update { ui ->
            if (index !in ui.pages.indices) ui else ui.copy(pages = ui.pages.toMutableList().also { it[index] = state })
        }
    }

    /** Reopen where the reader left off, unless that chapter was already finished. */
    private fun resumePage(total: Int): Int {
        startPageOverride?.let { if (it in 0 until total) return it }
        val p = progress.progress.value[mangaId] ?: return 0
        return if (p.lastChapterId == chapterId && p.lastPage in 0 until total - 1) p.lastPage else 0
    }

    private companion object {
        const val PARALLEL_FETCHES = 3
        const val PREFETCH_AHEAD = 5
        const val LONG_STRIP_TAG_ID = "3e2b8dae-350e-4ab8-a8ce-016e844b9f0d"
    }
}
