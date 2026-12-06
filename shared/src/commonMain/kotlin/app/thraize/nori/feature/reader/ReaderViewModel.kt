package app.thraize.nori.feature.reader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.thraize.nori.core.media.MediaSaver
import app.thraize.nori.data.Bookmark
import app.thraize.nori.core.util.NetworkMonitor
import app.thraize.nori.data.BookmarkStore
import app.thraize.nori.data.MangaRepository
import app.thraize.nori.data.downloads.DownloadState
import app.thraize.nori.data.ProgressStore
import app.thraize.nori.data.TitlePrefsStore
import app.thraize.nori.data.changedBy
import app.thraize.nori.data.withTitlePrefs
import app.thraize.nori.data.ReaderMode
import app.thraize.nori.data.chaptersAfter
import app.thraize.nori.data.shouldDownloadAhead
import app.thraize.nori.data.StatsStore
import app.thraize.nori.data.chapterBase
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
import app.thraize.nori.domain.sourceOf
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okio.FileSystem
import kotlin.time.TimeSource
import kotlin.time.TimeMark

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
    /** This title has reader options of its own (set from the reader's panel) that differ from the defaults. */
    val customized: Boolean = false,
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
    /**
     * Which pages belong to which chapter. One entry normally; in continuous reading each chapter that flowed on is
     * appended to [pages] and gets an entry, so page numbers and bookmarks can still be per chapter.
     */
    val segments: List<Segment> = emptyList(),
) {
    /** The chapter that page [page] (an index into [pages]) belongs to. */
    fun segmentAt(page: Int): Segment? = segments.lastOrNull { it.start <= page } ?: segments.firstOrNull()

    /** Page number within its own chapter (0-based). */
    fun localPage(page: Int): Int = page - (segmentAt(page)?.start ?: 0)

    /** Page count of the chapter page [page] belongs to. */
    fun localTotal(page: Int): Int = segmentAt(page)?.count ?: pages.size
}

/** One chapter's run of pages inside [ReaderUi.pages]. */
data class Segment(val chapterId: String, val start: Int, val count: Int)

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
    private val network: NetworkMonitor,
    private val stats: StatsStore,
) : ViewModel() {

    private val core = MutableStateFlow(ReaderUi())

    /** The global settings with this title's own reader choices laid over them, and whether it has any. */
    private val effectiveSettings = combine(settings.data, titlePrefs.prefs) { s, prefs ->
        val own = prefs[mangaId]
        s.withTitlePrefs(own) to (own != null && !own.isEmpty)
    }

    val state: StateFlow<ReaderUi> = combine(
        core, effectiveSettings, bookmarks.items, downloads.saved, downloads.progress,
    ) { ui, (s, customized), marks, saved, progress ->
        // In continuous reading the chapter under the reader changes as it scrolls; its state follows it.
        val current = ui.chapter?.id ?: chapterId
        ui.copy(
            settings = s,
            customized = customized,
            bookmarkedPages = marks.mapNotNullTo(HashSet()) { m ->
                ui.segments.firstOrNull { it.chapterId == m.chapterId }?.let { seg -> seg.start + m.page }
            },
            chapterDownload = saved[mangaId]?.chapters?.firstOrNull { it.chapter.id == current }?.state,
            chapterProgress = progress[current]?.let { it.done.toFloat() / it.total.coerceAtLeast(1) },
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ReaderUi())

    /** Short confirmations ("Page saved", …) for the reader to show briefly. */
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 4)

    private var manga: Manga? = null

    private var longStrip = false

    /** One chapter's pages inside the reader's flat page list. [session] is null for a chapter read from saved files. */
    private class Seg(
        val chapterId: String,
        val chapter: Chapter?,
        val previous: Chapter?,
        /** What the next-chapter button opens (with merged chapters, past the whole group). */
        val next: Chapter?,
        /** The chapter that comes right after this one in the list: what flows on below it in continuous reading. */
        val following: Chapter?,
        val start: Int,
        val count: Int,
        val session: ChapterSession?,
        val names: List<String>,
    )

    private class Built(val seg: Seg, val pages: List<PageState>, val sizes: Map<Int, ImageSize>)

    private val segs = mutableListOf<Seg>()

    /** Chapters finished in this reader, for "delete after reading" when it is left. */
    private val finishedHere = mutableSetOf<String>()

    /** Chapters whose "download ahead" has already been queued, so it happens once each. */
    private val aheadFor = mutableSetOf<String>()

    /** Every chapter of the title, oldest first. */
    private var ascending: List<Chapter> = emptyList()

    /** Flat page indexes already asked for. */
    private val requested = mutableSetOf<Int>()
    private var appending = false

    /** The chapter that failed to flow on, so a broken chapter isn't retried on every scroll. */
    private var failedNext: String? = null
    private val gate = Semaphore(PARALLEL_FETCHES)

    init {
        open()
    }

    fun open() {
        viewModelScope.launch {
            core.update { it.copy(loading = true, error = false) }
            segs.clear()
            requested.clear()
            appending = false
            failedNext = null
            val saved = downloads.saved.value[mangaId]
            val descending = try {
                repository.chapters(mangaId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                saved?.doneChapters?.map { it.chapter }.orEmpty()
            }
            ascending = descending.asReversed()
            val index = ascending.indexOfFirst { it.id == chapterId }
            val chapter = ascending.getOrNull(index) ?: saved?.chapters?.firstOrNull { it.chapter.id == chapterId }?.chapter
            val previous = displayPrevious(chapter)
            val next = displayNext(chapter)

            try {
                val built = buildSegment(chapterId, chapter, previous, next, following = ascending.getOrNull(index + 1)?.takeIf { index >= 0 }, start = 0)
                segs += built.seg
                val aspects = built.sizes.mapValues { it.value.aspect }
                val fromDevice = built.seg.session == null
                core.value = ReaderUi(
                    chapter = chapter, pages = built.pages, loading = false, previous = previous, next = next,
                    startPage = resumePage(built.pages.size), fromDevice = fromDevice,
                    maxAspect = aspects.values.maxOrNull() ?: 0f, pageAspects = aspects, pagePx = built.sizes,
                    longStripTag = longStrip, segments = listOf(Segment(chapterId, 0, built.pages.size)),
                )
                loadManga(saved?.manga)
                if (!fromDevice) onPageVisible(core.value.startPage)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                core.update { it.copy(loading = false, error = true, chapter = chapter, previous = previous, next = next) }
                findFallbacks(chapter, saved?.manga)
            }
        }
    }

    /** One chapter's pages: straight from its saved files when it is saved, else from its source, loaded page by page. */
    private suspend fun buildSegment(id: String, chapter: Chapter?, previous: Chapter?, next: Chapter?, following: Chapter?, start: Int): Built {
        val local = downloads.pagePaths(mangaId, id)
        if (local != null) {
            val sizes = withContext(Dispatchers.IO) {
                local.mapIndexedNotNull { i, path -> ImageSizes.read(fs, path)?.let { (start + i) to it } }.toMap()
            }
            val seg = Seg(id, chapter, previous, next, following, start, local.size, session = null, names = emptyList())
            return Built(seg, local.map { PageState.Ready(it.toString()) }, sizes)
        }
        val s = ChapterSession(id, repository, fetcher, settings.current.readerQuality)
        val names = s.pageNames()
        if (names.isEmpty()) throw IllegalStateException("Chapter has no pages")
        return Built(Seg(id, chapter, previous, next, following, start, names.size, s, names), names.map { PageState.Loading }, emptyMap())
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

    /** Called as the reader moves: records progress and keeps the next pages coming. [index] is into the flat page list. */
    fun onPageVisible(index: Int) {
        val ui = core.value
        val total = ui.pages.size
        if (total == 0) return
        val page = index.coerceIn(0, total - 1)
        val seg = segs.lastOrNull { it.start <= page } ?: return
        val local = page - seg.start
        // Incognito (Noir): reading an adult-source title leaves no progress, history or stats behind.
        if (!settings.isIncognito(mangaId)) {
            val finishedNow = local >= seg.count - 1 && seg.chapterId !in progress.progress.value[mangaId]?.readChapterIds.orEmpty()
            progress.record(
                mangaId = mangaId,
                chapterId = seg.chapterId,
                chapterLabel = seg.chapter?.label ?: "Chapter",
                page = local,
                finished = local >= seg.count - 1,
            )
            countReading(finishedNow)
        }
        if (local >= seg.count - 1) finishedHere += seg.chapterId
        downloadAhead(seg, local)
        // Reading on into the next chapter: the title bar and the previous / next buttons follow what is on screen.
        val here = seg.chapter
        if (here != null && ui.chapter?.id != here.id) {
            core.update { it.copy(chapter = here, previous = seg.previous, next = seg.next) }
        }
        for (i in (page - 1)..(page + PREFETCH_AHEAD)) schedule(i)
        maybeAppendNext(page)
    }

    private var lastTurn: TimeMark? = null

    /**
     * Stats: time since the last page turn (a long pause counts as a short one, so leaving the reader open does not add up
     * to hours), and, the first time a chapter is finished, which story, genres and source it was. Adult-source titles
     * add to the totals but are never named.
     */
    private fun countReading(finishedChapter: Boolean) {
        lastTurn?.let { stats.addSeconds(minOf(it.elapsedNow().inWholeSeconds, MAX_PAUSE_SECONDS).toInt()) }
        lastTurn = TimeSource.Monotonic.markNow()
        val title = manga ?: return
        if (finishedChapter && !title.source.noirOnly) {
            stats.noteChapter(
                mangaId, title.title, title.source.title,
                title.tags.filter { it.group.equals("genre", ignoreCase = true) }.map { it.name },
            )
        }
    }

    /**
     * "Download ahead": once you are halfway through a chapter, the next few are saved to the device (once per chapter,
     * and only on a connection that is not metered when that is what was asked for).
     */
    private fun downloadAhead(seg: Seg, localPage: Int) {
        val s = settings.current
        if (s.downloadAhead <= 0) return // the common case: skip even asking the network monitor
        val go = shouldDownloadAhead(
            count = s.downloadAhead,
            wifiOnly = s.downloadAheadWifiOnly,
            metered = network.isMetered(),
            localPage = localPage,
            pagesInChapter = seg.count,
            alreadyQueued = seg.chapterId in aheadFor,
        )
        val title = manga ?: return
        if (!go) return
        aheadFor += seg.chapterId
        val next = chaptersAfter(ascending, seg.chapterId, s.downloadAhead)
        if (next.isNotEmpty()) downloads.enqueue(title, next)
    }

    /**
     * Leaving the reader: with "delete after reading", the saved chapters finished here are removed. It waits until now
     * so the pages on screen are never pulled out from under the reader.
     */
    fun onLeave() {
        // An imported file is the only copy there is: it is never cleared away after reading.
        if (!settings.current.deleteAfterRead || finishedHere.isEmpty() || sourceOf(mangaId) == SourceKind.Local) return
        val saved = finishedHere.filter { downloads.stateOf(mangaId, it)?.state == DownloadState.Done }.toSet()
        if (saved.isNotEmpty()) downloads.remove(mangaId, saved)
        finishedHere.removeAll(saved)
    }

    /** Continuous reading: the next chapter's pages follow the last page, once the reader gets near the end. */
    private fun maybeAppendNext(page: Int) {
        val last = segs.lastOrNull() ?: return
        val next = last.following ?: return
        if (appending || failedNext == next.id || page < last.start + last.count - APPEND_AHEAD) return
        if (!flowsInto(last, next)) return
        appending = true
        viewModelScope.launch {
            try {
                val at = ascending.indexOfFirst { it.id == next.id }
                val built = buildSegment(
                    next.id, next,
                    previous = displayPrevious(next),
                    next = displayNext(next),
                    following = ascending.getOrNull(at + 1)?.takeIf { at >= 0 },
                    start = core.value.pages.size,
                )
                segs += built.seg
                core.update { ui ->
                    ui.copy(
                        pages = ui.pages + built.pages,
                        segments = ui.segments + Segment(next.id, built.seg.start, built.seg.count),
                        pagePx = ui.pagePx + built.sizes,
                        pageAspects = ui.pageAspects + built.sizes.mapValues { it.value.aspect },
                        maxAspect = maxOf(ui.maxAspect, built.sizes.values.maxOfOrNull { it.aspect } ?: 0f),
                    )
                }
                for (i in built.seg.start until built.seg.start + PREFETCH_AHEAD) schedule(i)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Leave the end of this chapter as it is; pulling past it still opens the next one the usual way.
                failedNext = next.id
            } finally {
                appending = false
            }
        }
    }

    /**
     * Whether [next] simply continues below [last]: always in continuous reading (every reading mode), and with "merge
     * chapters" whenever [next] is a decimal part of the same whole chapter (21 -> 21.1 -> 21.5), continuous or not.
     */
    private fun flowsInto(last: Seg, next: Chapter): Boolean {
        val s = settings.current.withTitlePrefs(titlePrefs.prefs.value[mangaId])
        if (s.continuous) return true
        val base = chapterBase(next.number) ?: return false
        return s.mergeChapters && base == chapterBase(last.chapter?.number)
    }

    /** The chapter the next-chapter button opens: with merge on, the first one after this chapter's whole-number group. */
    private fun displayNext(chapter: Chapter?): Chapter? {
        val i = ascending.indexOfFirst { it.id == chapter?.id }
        if (i < 0) return null
        val base = chapterBase(chapter?.number)
        if (!settings.current.mergeChapters || base == null) return ascending.getOrNull(i + 1)
        return ascending.drop(i + 1).firstOrNull { chapterBase(it.number) != base }
    }

    /** The chapter the previous-chapter button opens: with merge on, the start of the group before this one. */
    private fun displayPrevious(chapter: Chapter?): Chapter? {
        val i = ascending.indexOfFirst { it.id == chapter?.id }
        if (i <= 0) return null
        val base = chapterBase(chapter?.number)
        if (!settings.current.mergeChapters || base == null) return ascending.getOrNull(i - 1)
        val before = ascending.take(i).lastOrNull { chapterBase(it.number) != base } ?: return null
        val beforeBase = chapterBase(before.number) ?: return before
        return ascending.first { chapterBase(it.number) == beforeBase } // the group's first chapter (21, not 21.5)
    }

    fun retryPage(index: Int) {
        requested.remove(index)
        setPage(index, PageState.Loading)
        schedule(index)
    }

    /**
     * Reader options changed from the reader's panel. How this title is read (layout, look, pace, what happens at a
     * chapter's end) is remembered for this title only, so a manhwa can stay in Scroll while a manga stays in
     * right-to-left Flip; the defaults in You → Reading are untouched. Reduce motion and volume keys describe the
     * device, not the title, so they are changed globally.
     */
    fun updateSettings(transform: (SettingsData) -> SettingsData) {
        val before = state.value.settings
        val after = transform(before)
        // An incognito title leaves no file behind: its choices last until the app closes.
        titlePrefs.update(mangaId, persist = !settings.isIncognito(mangaId)) { it.changedBy(before, after) }
        if (after.reduceMotion != before.reduceMotion || after.volumeKeys != before.volumeKeys) {
            settings.update { it.copy(reduceMotion = after.reduceMotion, volumeKeys = after.volumeKeys) }
        }
    }

    /** Back to the defaults for this title. */
    fun resetTitleSettings() = titlePrefs.clear(mangaId)

    private fun schedule(index: Int) {
        val seg = segs.lastOrNull { it.start <= index } ?: return
        val s = seg.session ?: return
        val local = index - seg.start
        if (local !in seg.names.indices || !requested.add(index)) return
        viewModelScope.launch {
            val target = cache.chapterDir(seg.chapterId) / pageFileName(local, seg.names[local])
            val ok = try {
                gate.withPermit { if (!fs.exists(target)) s.fetch(local, target) }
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
        // [page] is into the flat list; a bookmark belongs to the chapter that page is in.
        val seg = segs.lastOrNull { it.start <= page }
        val chapter = seg?.chapter ?: core.value.chapter
        val added = bookmarks.toggle(
            Bookmark(
                mangaId = mangaId,
                mangaTitle = manga?.title.orEmpty(),
                coverFile = manga?.coverFile,
                chapterId = seg?.chapterId ?: chapterId,
                chapterLabel = chapter?.label ?: "Chapter",
                page = page - (seg?.start ?: 0),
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
            val seg = segs.lastOrNull { it.start <= page }
            val name = "$title-${(seg?.chapter ?: core.value.chapter)?.number ?: "ch"}-p${page - (seg?.start ?: 0) + 1}.$ext"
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

        /** A pause longer than this between page turns is counted as this long. */
        const val MAX_PAUSE_SECONDS = 90L

        /** Continuous reading starts loading the next chapter when this few pages are left. */
        const val APPEND_AHEAD = 6
        const val LONG_STRIP_TAG_ID = "3e2b8dae-350e-4ab8-a8ce-016e844b9f0d"
    }
}
