package app.thraize.nori.data

import app.thraize.nori.core.storage.AppScope
import app.thraize.nori.core.storage.JsonStore
import app.thraize.nori.domain.Manga
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable
data class MangaProgress(
    val lastChapterId: String,
    val lastChapterLabel: String,
    val lastPage: Int,
    val readChapterIds: Set<String> = emptySet(),
    /** Monotonic counter (no clock needed): bigger = more recently read. */
    val sequence: Long = 0,
)

@Serializable
data class ProgressData(val byManga: Map<String, MangaProgress> = emptyMap())

/** Where the user is in each manga, plus which chapters they've finished. */
class ProgressStore(
    private val store: JsonStore<ProgressData>,
    private val app: AppScope,
    private val stats: StatsStore,
) {
    private val _data = MutableStateFlow(store.readOrDefault().byManga)
    val progress: StateFlow<Map<String, MangaProgress>> = _data.asStateFlow()

    /** Read everything from disk again (after a restore). */
    fun reload() { _data.value = store.readOrDefault().byManga }

    fun record(mangaId: String, chapterId: String, chapterLabel: String, page: Int, finished: Boolean) {
        val old = _data.value[mangaId]
        // Count a page only when it actually changed: the reader reports on every layout pass too.
        if (old?.lastChapterId != chapterId || old.lastPage != page) stats.addPage()
        // Finishing a chapter counts once, the first time that chapter is completed.
        if (finished && chapterId !in old?.readChapterIds.orEmpty()) stats.addChapter()

        _data.update { map ->
            val prev = map[mangaId]
            val next = (map.values.maxOfOrNull { it.sequence } ?: 0L) + 1
            map + (mangaId to MangaProgress(
                lastChapterId = chapterId,
                lastChapterLabel = chapterLabel,
                lastPage = page,
                readChapterIds = if (finished) (prev?.readChapterIds.orEmpty() + chapterId) else prev?.readChapterIds.orEmpty(),
                sequence = next,
            ))
        }
        val snapshot = ProgressData(_data.value)
        app.scope.launch { store.write(snapshot) }
    }

    /**
     * Marks chapters as read without opening them ("read up to here", "mark as read"). [lastId]/[lastLabel] become
     * the resume point only when the title has no progress yet; reading already under way keeps its own place.
     */
    fun markRead(mangaId: String, chapterIds: Set<String>, lastId: String, lastLabel: String) {
        if (chapterIds.isEmpty()) return
        _data.update { map ->
            val prev = map[mangaId]
            val next = (map.values.maxOfOrNull { it.sequence } ?: 0L) + 1
            map + (mangaId to (prev?.copy(readChapterIds = prev.readChapterIds + chapterIds, sequence = next)
                ?: MangaProgress(lastChapterId = lastId, lastChapterLabel = lastLabel, lastPage = 0, readChapterIds = chapterIds, sequence = next)))
        }
        persist()
    }

    fun markUnread(mangaId: String, chapterIds: Set<String>) {
        _data.update { map ->
            val prev = map[mangaId] ?: return@update map
            map + (mangaId to prev.copy(readChapterIds = prev.readChapterIds - chapterIds))
        }
        persist()
    }

    private fun persist() {
        val snapshot = ProgressData(_data.value)
        app.scope.launch { store.write(snapshot) }
    }
}

@Serializable
data class LibraryData(val items: List<Manga> = emptyList())

/** Titles the user keeps on their shelf. Local only: there are no accounts. */
class LibraryStore(
    private val store: JsonStore<LibraryData>,
    private val app: AppScope,
) {
    private val _items = MutableStateFlow(store.readOrDefault().items)
    val items: StateFlow<List<Manga>> = _items.asStateFlow()

    /** Read everything from disk again (after a restore). */
    fun reload() { _items.value = store.readOrDefault().items }

    fun contains(id: String): Boolean = _items.value.any { it.id == id }

    /** Puts [manga] in the library unless it is already there. */
    fun add(manga: Manga) {
        if (contains(manga.id)) return
        toggle(manga)
    }

    fun toggle(manga: Manga) {
        _items.update { list ->
            if (list.any { it.id == manga.id }) list.filterNot { it.id == manga.id } else listOf(manga) + list
        }
        val snapshot = LibraryData(_items.value)
        app.scope.launch { store.write(snapshot) }
    }
}

@Serializable
data class Bookmark(
    val mangaId: String,
    val mangaTitle: String,
    val coverFile: String?,
    val chapterId: String,
    val chapterLabel: String,
    /** 0-based page index. */
    val page: Int,
    /** Bigger = added more recently. */
    val sequence: Long = 0,
)

@Serializable
data class BookmarkData(val items: List<Bookmark> = emptyList())

/** Pages the user bookmarked while reading. Local only. */
class BookmarkStore(
    private val store: JsonStore<BookmarkData>,
    private val app: AppScope,
) {
    private val _items = MutableStateFlow(store.readOrDefault().items)
    val items: StateFlow<List<Bookmark>> = _items.asStateFlow()

    fun reload() { _items.value = store.readOrDefault().items }

    fun isBookmarked(chapterId: String, page: Int): Boolean =
        _items.value.any { it.chapterId == chapterId && it.page == page }

    /** Adds the bookmark, or removes it if that page is already bookmarked. Returns true if it's now bookmarked. */
    fun toggle(bookmark: Bookmark): Boolean {
        var added = false
        _items.update { list ->
            if (list.any { it.chapterId == bookmark.chapterId && it.page == bookmark.page }) {
                added = false
                list.filterNot { it.chapterId == bookmark.chapterId && it.page == bookmark.page }
            } else {
                added = true
                val next = (list.maxOfOrNull { it.sequence } ?: 0L) + 1
                listOf(bookmark.copy(sequence = next)) + list
            }
        }
        val snapshot = BookmarkData(_items.value)
        app.scope.launch { store.write(snapshot) }
        return added
    }
}
