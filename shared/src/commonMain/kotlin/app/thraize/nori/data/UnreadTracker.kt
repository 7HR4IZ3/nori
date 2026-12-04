package app.thraize.nori.data

import app.thraize.nori.domain.Manga
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll

/**
 * Which chapters each kept title has, so the Library can show "3 new" badges. Chapter lists are fetched in the
 * background, two at a time, for the titles on screen; only the ids are kept (a few KB per title), and "unread"
 * is worked out against reading progress when it is shown, so finishing a chapter updates the badge at once.
 */
class UnreadTracker(
    private val repository: MangaRepository,
) {
    private val _chapterIds = MutableStateFlow<Map<String, Set<String>>>(emptyMap())
    val chapterIds: StateFlow<Map<String, Set<String>>> = _chapterIds.asStateFlow()

    private val gate = Semaphore(PARALLEL)

    /** Looks up chapter lists for [titles] that aren't known yet. A title that can't be reached just gets no badge. */
    suspend fun refresh(titles: List<Manga>) {
        val todo = titles.map { it.id }.distinct().filter { it !in _chapterIds.value }.take(MAX_TITLES)
        if (todo.isEmpty()) return
        coroutineScope {
            todo.map { id ->
                async {
                    gate.withPermit {
                        try {
                            val ids = repository.chapters(id).mapTo(HashSet()) { it.id }
                            _chapterIds.update { it + (id to ids) }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            // no badge for this one
                        }
                    }
                }
            }.awaitAll()
        }
    }

    private companion object {
        const val PARALLEL = 2
        const val MAX_TITLES = 60
    }
}

/** Chapters of a title not yet read, or null when its chapter list isn't known. */
fun unreadCount(known: Set<String>?, read: Set<String>): Int? = known?.count { it !in read }
