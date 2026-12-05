package app.thraize.nori.data.downloads

import app.thraize.nori.core.storage.AppDirs
import app.thraize.nori.core.storage.AppScope
import app.thraize.nori.core.storage.JsonStore
import app.thraize.nori.data.ImportedShelf
import app.thraize.nori.data.MangaRepository
import app.thraize.nori.data.Settings
import app.thraize.nori.data.pages.ChapterSession
import app.thraize.nori.data.pages.PageFetcher
import app.thraize.nori.data.pages.pageFileName
import app.thraize.nori.domain.Chapter
import app.thraize.nori.domain.CoverSize
import app.thraize.nori.domain.Manga
import app.thraize.nori.domain.coverUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.nullable
import okio.FileSystem
import okio.Path

@Serializable
enum class DownloadState { Queued, Downloading, Done, Failed, Paused }

@Serializable
data class SavedChapter(
    val chapter: Chapter,
    val state: DownloadState,
    /** File names inside the chapter folder, in reading order. Only set once [state] is Done. */
    val pageFiles: List<String> = emptyList(),
    val bytes: Long = 0,
)

@Serializable
data class SavedManga(
    val manga: Manga,
    /** File name of the saved cover inside the manga folder, so the Downloads tab works offline. */
    val coverFile: String? = null,
    val chapters: List<SavedChapter> = emptyList(),
) {
    val doneChapters: List<SavedChapter> get() = chapters.filter { it.state == DownloadState.Done }
    val bytes: Long get() = doneChapters.sumOf { it.bytes }
}

data class DownloadProgress(val done: Int, val total: Int)

/**
 * Saves chapters to local storage for offline reading.
 *
 * - One chapter at a time (the `/at-home` endpoint is limited to 40/min); pages within a chapter
 *   download 3 at a time.
 * - State lives in a per-manga `manifest.json` next to the page files, so it survives restarts.
 * - Downloads run while the app process is alive. Chapters interrupted by a restart come back as
 *   [DownloadState.Paused] and resume (skipping pages already on disk) via [resumeAll].
 */
class DownloadManager(
    private val fs: FileSystem,
    private val dirs: AppDirs,
    private val app: AppScope,
    private val repository: MangaRepository,
    private val fetcher: PageFetcher,
    private val settings: Settings,
) : ImportedShelf {
    private val _saved = MutableStateFlow<Map<String, SavedManga>>(emptyMap())
    val saved: StateFlow<Map<String, SavedManga>> = _saved.asStateFlow()

    private val _progress = MutableStateFlow<Map<String, DownloadProgress>>(emptyMap())
    val progress: StateFlow<Map<String, DownloadProgress>> = _progress.asStateFlow()

    /**
     * How many chapters are waiting or downloading. The platform uses this to keep the app alive while saving
     * (an Android foreground service, an iOS background task) and to let go again when it reaches zero.
     */
    val pending: StateFlow<Int> = _saved
        .map { all -> all.values.sumOf { m -> m.chapters.count { it.state == DownloadState.Queued || it.state == DownloadState.Downloading } } }
        .stateIn(app.scope, SharingStarted.Eagerly, 0)

    private val queue = Channel<String>(Channel.UNLIMITED)
    private val persistLock = Mutex()
    private var activeChapterId: String? = null
    private var activeJob: Job? = null

    init {
        _saved.value = loadManifests()
        app.scope.launch { for (chapterId in queue) process(chapterId) }
    }

    // region Queries

    fun chapterDir(mangaId: String, chapterId: String): Path = dirs.downloads / mangaId / chapterId

    fun coverPath(saved: SavedManga): Path? = saved.coverFile?.let { dirs.downloads / saved.manga.id / it }

    override fun savedTitle(mangaId: String): SavedManga? = _saved.value[mangaId]

    fun stateOf(mangaId: String, chapterId: String): SavedChapter? =
        _saved.value[mangaId]?.chapters?.firstOrNull { it.chapter.id == chapterId }

    /** Local page files for a fully saved chapter, or null if it isn't saved. */
    fun pagePaths(mangaId: String, chapterId: String): List<Path>? {
        val c = stateOf(mangaId, chapterId)?.takeIf { it.state == DownloadState.Done } ?: return null
        val dir = chapterDir(mangaId, chapterId)
        return c.pageFiles.map { dir / it }
    }

    val totalBytes: Long get() = _saved.value.values.sumOf { it.bytes }

    // endregion

    // region Commands

    fun enqueue(manga: Manga, chapters: List<Chapter>) {
        val toQueue = mutableListOf<String>()
        _saved.update { map ->
            val existing = map[manga.id] ?: SavedManga(manga)
            val byId = existing.chapters.associateBy { it.chapter.id }.toMutableMap()
            chapters.forEach { ch ->
                val current = byId[ch.id]
                if (current == null || current.state == DownloadState.Failed || current.state == DownloadState.Paused) {
                    byId[ch.id] = SavedChapter(ch, DownloadState.Queued)
                    toQueue += ch.id
                }
            }
            map + (manga.id to existing.copy(manga = manga, chapters = sortChapters(byId.values)))
        }
        if (toQueue.isEmpty()) return
        persist(manga.id)
        app.scope.launch { ensureCover(manga) }
        toQueue.forEach { queue.trySend(it) }
    }

    /**
     * Registers chapters whose pages are already in their folders (an imported file): they are saved the way a finished download
     * is, so the reader, Downloads tab and Detail treat them like any saved chapter, with nothing to fetch.
     */
    override fun addImported(manga: Manga, chapters: List<SavedChapter>, coverFile: String?) {
        _saved.update { map ->
            val existing = map[manga.id] ?: SavedManga(manga)
            val byId = existing.chapters.associateBy { it.chapter.id }.toMutableMap()
            chapters.forEach { byId[it.chapter.id] = it }
            map + (manga.id to existing.copy(manga = manga, coverFile = coverFile ?: existing.coverFile, chapters = sortChapters(byId.values)))
        }
        persist(manga.id)
    }

    /** Deletes saved/queued chapters (cancelling an in-flight one) and their files. */
    fun remove(mangaId: String, chapterIds: Set<String>) {
        if (activeChapterId in chapterIds) activeJob?.cancel()
        _saved.update { map ->
            val m = map[mangaId] ?: return@update map
            val remaining = m.chapters.filterNot { it.chapter.id in chapterIds }
            if (remaining.isEmpty()) map - mangaId else map + (mangaId to m.copy(chapters = remaining))
        }
        _progress.update { it - chapterIds }
        app.scope.launch {
            withContext(Dispatchers.IO) {
                chapterIds.forEach { runCatching { fs.deleteRecursively(chapterDir(mangaId, it)) } }
                if (_saved.value[mangaId] == null) runCatching { fs.deleteRecursively(dirs.downloads / mangaId) }
            }
            if (_saved.value[mangaId] != null) persist(mangaId)
        }
    }

    fun removeManga(mangaId: String) {
        val ids = _saved.value[mangaId]?.chapters?.map { it.chapter.id }?.toSet() ?: return
        remove(mangaId, ids)
    }

    /** Re-queues everything that was interrupted or failed. */
    fun resumeAll() {
        val ids = mutableListOf<String>()
        val touched = mutableSetOf<String>()
        _saved.update { map ->
            map.mapValues { (mangaId, m) ->
                m.copy(chapters = m.chapters.map { c ->
                    if (c.state == DownloadState.Paused || c.state == DownloadState.Failed) {
                        ids += c.chapter.id
                        touched += mangaId
                        c.copy(state = DownloadState.Queued)
                    } else c
                })
            }
        }
        touched.forEach { persist(it) }
        ids.forEach { queue.trySend(it) }
    }

    /** Pause a set of chapters: cancels the one in flight and holds the rest in the queue. */
    fun pause(mangaId: String, chapterIds: Set<String>) {
        if (activeChapterId in chapterIds) activeJob?.cancel()
        _saved.update { map ->
            val m = map[mangaId] ?: return@update map
            map + (mangaId to m.copy(chapters = m.chapters.map { c ->
                if (c.chapter.id in chapterIds &&
                    (c.state == DownloadState.Queued || c.state == DownloadState.Downloading)
                ) {
                    c.copy(state = DownloadState.Paused)
                } else c
            }))
        }
        _progress.update { it - chapterIds }
        persist(mangaId)
    }

    /** Put paused / failed chapters back in the queue. */
    fun resume(mangaId: String, chapterIds: Set<String>) {
        val ids = mutableListOf<String>()
        _saved.update { map ->
            val m = map[mangaId] ?: return@update map
            map + (mangaId to m.copy(chapters = m.chapters.map { c ->
                if (c.chapter.id in chapterIds &&
                    (c.state == DownloadState.Paused || c.state == DownloadState.Failed)
                ) {
                    ids += c.chapter.id
                    c.copy(state = DownloadState.Queued)
                } else c
            }))
        }
        if (ids.isEmpty()) return
        persist(mangaId)
        ids.forEach { queue.trySend(it) }
    }

    /** Pause everything that's waiting or downloading. */
    fun pauseAll() {
        val active = activeChapterId
        if (active != null) activeJob?.cancel()
        val touched = mutableSetOf<String>()
        _saved.update { map ->
            map.mapValues { (mangaId, m) ->
                val paused = m.chapters.map { c ->
                    if (c.state == DownloadState.Queued || c.state == DownloadState.Downloading) {
                        touched += mangaId
                        c.copy(state = DownloadState.Paused)
                    } else c
                }
                m.copy(chapters = paused)
            }
        }
        _progress.update { it - (active?.let { setOf(it) } ?: emptySet()) }
        touched.forEach { persist(it) }
    }

    // endregion

    // region Worker

    private suspend fun process(chapterId: String) {
        val (mangaId, saved) = _saved.value.entries
            .firstNotNullOfOrNull { (id, m) -> m.chapters.firstOrNull { it.chapter.id == chapterId }?.let { id to it } }
            ?: return
        if (saved.state != DownloadState.Queued) return // removed or already handled

        val job = app.scope.launch { download(mangaId, saved.chapter) }
        activeChapterId = chapterId
        activeJob = job
        job.join()
        activeChapterId = null
        activeJob = null
    }

    private suspend fun download(mangaId: String, chapter: Chapter) {
        val chapterId = chapter.id
        try {
            setState(mangaId, chapterId, DownloadState.Downloading)
            val session = ChapterSession(chapterId, repository, fetcher, settings.current.downloadQuality)
            val names = session.pageNames()
            val dir = chapterDir(mangaId, chapterId)
            withContext(Dispatchers.IO) { fs.createDirectories(dir) }

            _progress.update { it + (chapterId to DownloadProgress(0, names.size)) }
            val gate = Semaphore(PAGE_CONCURRENCY)
            coroutineScope {
                names.indices.map { i ->
                    async {
                        gate.withPermit {
                            val target = dir / pageFileName(i, names[i])
                            if (!fs.exists(target)) session.fetch(i, target) // resume: skip finished pages
                            _progress.update { p ->
                                val cur = p[chapterId] ?: DownloadProgress(0, names.size)
                                p + (chapterId to cur.copy(done = cur.done + 1))
                            }
                        }
                    }
                }.awaitAll()
            }

            val files = names.indices.map { pageFileName(it, names[it]) }
            val bytes = withContext(Dispatchers.IO) { files.sumOf { fs.metadataOrNull(dir / it)?.size ?: 0L } }
            replaceChapter(mangaId, chapterId) { it.copy(state = DownloadState.Done, pageFiles = files, bytes = bytes) }
        } catch (e: CancellationException) {
            throw e // remove() already updated state
        } catch (e: Exception) {
            setState(mangaId, chapterId, DownloadState.Failed)
        } finally {
            _progress.update { it - chapterId }
        }
    }

    private suspend fun ensureCover(manga: Manga) {
        val url = manga.coverUrl(CoverSize.Medium512) ?: return
        val file = "cover.jpg"
        val target = dirs.downloads / manga.id / file
        runCatching {
            if (!fs.exists(target)) fetcher.fetch(url, target)
            _saved.update { map ->
                val m = map[manga.id] ?: return@update map
                map + (manga.id to m.copy(coverFile = file))
            }
            persist(manga.id)
        }
    }

    // endregion

    // region State + persistence

    private fun setState(mangaId: String, chapterId: String, state: DownloadState) {
        replaceChapter(mangaId, chapterId) { it.copy(state = state) }
    }

    private fun replaceChapter(mangaId: String, chapterId: String, transform: (SavedChapter) -> SavedChapter) {
        var changed = false
        _saved.update { map ->
            val m = map[mangaId] ?: return@update map
            if (m.chapters.none { it.chapter.id == chapterId }) return@update map
            changed = true
            map + (mangaId to m.copy(chapters = m.chapters.map { if (it.chapter.id == chapterId) transform(it) else it }))
        }
        if (changed) persist(mangaId)
    }

    private fun sortChapters(chapters: Collection<SavedChapter>): List<SavedChapter> =
        chapters.sortedByDescending { it.chapter.number?.toDoubleOrNull() ?: Double.NEGATIVE_INFINITY }

    /** Writes the *latest* state at write time, so out-of-order launches can't clobber newer data. */
    private fun persist(mangaId: String) {
        app.scope.launch {
            persistLock.withLock {
                val value = _saved.value[mangaId] ?: return@withLock
                manifestStore(mangaId).write(value)
            }
        }
    }

    private fun manifestStore(mangaId: String) = JsonStore(
        fs, dirs.downloads / mangaId / "manifest.json", SavedManga.serializer().nullable, null,
    )

    private fun loadManifests(): Map<String, SavedManga> {
        val root = dirs.downloads
        val children = fs.listOrNull(root) ?: return emptyMap()
        return children.mapNotNull { dir ->
            val saved = JsonStore(fs, dir / "manifest.json", SavedManga.serializer().nullable, null).readOrDefault()
                ?: return@mapNotNull null
            // Anything mid-flight when the app died is paused, never silently restarted.
            val fixed = saved.copy(chapters = saved.chapters.map {
                if (it.state == DownloadState.Queued || it.state == DownloadState.Downloading) {
                    it.copy(state = DownloadState.Paused)
                } else it
            })
            saved.manga.id to fixed
        }.toMap()
    }

    // endregion

    private companion object {
        const val PAGE_CONCURRENCY = 3
    }
}
