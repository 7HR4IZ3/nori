package app.thraize.nori.feature.genre

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.thraize.nori.data.MangaRepository
import app.thraize.nori.data.remote.MangaOrder
import app.thraize.nori.data.remote.MangaQuery
import app.thraize.nori.domain.Manga
import app.thraize.nori.domain.MangaStats
import app.thraize.nori.feature.explore.ExploreSort
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class GenreUi(
    val items: List<Manga> = emptyList(),
    val stats: Map<String, MangaStats> = emptyMap(),
    val sort: ExploreSort = ExploreSort.Best,
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val error: Boolean = false,
    val endReached: Boolean = false,
)

/** All titles carrying one tag, with the same sort and endless scroll as Explore. */
class GenreViewModel(
    private val tagId: String,
    private val repository: MangaRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(GenreUi())
    val state: StateFlow<GenreUi> = _state.asStateFlow()

    private var job: Job? = null

    init {
        reload()
    }

    fun setSort(sort: ExploreSort) {
        if (sort == _state.value.sort) return
        _state.update { it.copy(sort = sort) }
        reload()
    }

    fun reload() {
        job?.cancel()
        job = viewModelScope.launch {
            _state.update { it.copy(loading = true, error = false, endReached = false) }
            try {
                val page = fetch(0)
                _state.update { it.copy(items = page, loading = false, endReached = page.size < PAGE_SIZE) }
                loadStats(page)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(items = emptyList(), loading = false, error = true) }
            }
        }
    }

    fun loadMore() {
        val s = _state.value
        if (s.loading || s.loadingMore || s.endReached || s.error) return
        if (s.items.size + PAGE_SIZE > MAX_OFFSET) {
            _state.update { it.copy(endReached = true) }
            return
        }
        job = viewModelScope.launch {
            _state.update { it.copy(loadingMore = true) }
            try {
                val page = fetch(s.items.size)
                val known = _state.value.items.mapTo(HashSet()) { it.id }
                val fresh = page.filter { it.id !in known }
                _state.update { it.copy(items = it.items + fresh, loadingMore = false, endReached = page.size < PAGE_SIZE) }
                loadStats(fresh)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loadingMore = false, endReached = true) }
            }
        }
    }

    private suspend fun fetch(offset: Int): List<Manga> {
        val order = when (_state.value.sort) {
            ExploreSort.Best -> MangaOrder.FollowedCount
            ExploreSort.Updated -> MangaOrder.LatestUploadedChapter
            ExploreSort.TopRated -> MangaOrder.Rating
            ExploreSort.New -> MangaOrder.CreatedAt
        }
        return repository.search(
            MangaQuery(limit = PAGE_SIZE, offset = offset, order = order, includedTags = listOf(tagId)),
        )
    }

    private suspend fun loadStats(items: List<Manga>) {
        val stats = runCatching { repository.statistics(items.map { it.id }) }.getOrNull() ?: return
        _state.update { it.copy(stats = it.stats + stats) }
    }

    private companion object {
        const val PAGE_SIZE = 24
        const val MAX_OFFSET = 10_000
    }
}
