package app.thraize.nori.feature.explore

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.thraize.nori.data.ExploreFilters
import app.thraize.nori.data.MangaRepository
import app.thraize.nori.data.Settings
import app.thraize.nori.data.remote.MangaOrder
import app.thraize.nori.data.remote.MangaQuery
import app.thraize.nori.domain.ContentRating
import app.thraize.nori.domain.Manga
import app.thraize.nori.domain.MangaStats
import app.thraize.nori.domain.MangaTag
import app.thraize.nori.data.SearchHistoryStore
import app.thraize.nori.data.mergeDuplicates
import app.thraize.nori.data.source.extractSourceToken
import app.thraize.nori.domain.SourceKind
import app.thraize.nori.domain.source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import app.thraize.nori.data.source.titleIdFromLink
import app.thraize.nori.domain.sourceOf
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ExploreSort(val label: String) {
    Best("Best"),
    Updated("Updated"),
    TopRated("Top rated"),
    New("New"),
}

data class ExploreUi(
    val query: String = "",
    val sort: ExploreSort = ExploreSort.Best,
    val items: List<Manga> = emptyList(),
    val stats: Map<String, MangaStats> = emptyMap(),
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val error: Boolean = false,
    val endReached: Boolean = false,
    /** A random pick waiting to be opened by the screen. */
    val surprise: Manga? = null,
    val surprising: Boolean = false,
    val filters: ExploreFilters = ExploreFilters(),
    /** Sources the search is limited to; empty means all of them (the default). */
    val scope: Set<SourceKind> = emptySet(),
    /** The sources that are on, for the scope menu. */
    val sources: List<SourceKind> = emptyList(),
    /** Recent searches, newest first, shown while the field is empty. */
    val history: List<String> = emptyList(),
    /** Genre chips offered by the filter sheet. */
    val tags: List<MangaTag> = emptyList(),
    /** Ratings the current 18+ preference allows. */
    val allowedRatings: List<ContentRating> = listOf(ContentRating.Safe, ContentRating.Suggestive),
)

@OptIn(FlowPreview::class)
class ExploreViewModel(
    private val repository: MangaRepository,
    private val settings: Settings,
    private val searchHistory: SearchHistoryStore,
) : ViewModel() {
    private val _state = MutableStateFlow(
        ExploreUi(
            filters = settings.current.exploreFilters,
            allowedRatings = settings.allowedRatings(),
            sources = repository.sourceKinds,
        ),
    )
    val state: StateFlow<ExploreUi> = _state.asStateFlow()

    private val query = MutableStateFlow("")
    private var job: Job? = null

    init {
        reload()
        // Search as you type, without hammering the API on every keystroke.
        viewModelScope.launch {
            // A letter or two is not a search yet: wait for a real word before asking every source, then wait out the typing.
            query.drop(1).debounce(600).filter { it.isEmpty() || it.length >= 2 }.distinctUntilChanged().collectLatest {
                // A search the reader paused on is worth remembering; one that was typed through is not.
                if (it.isNotEmpty() && !(settings.current.noir && settings.current.noirIncognito)) searchHistory.add(it)
                reload()
            }
        }
        viewModelScope.launch { searchHistory.items.collect { h -> _state.update { it.copy(history = h) } } }
        viewModelScope.launch {
            settings.matureEnabled.drop(1).collect {
                _state.update { it.copy(allowedRatings = settings.allowedRatings()) }
                reload()
            }
        }
        // Noir mode adds or removes whole sources: refresh the scope menu, and drop a scope that no longer exists.
        viewModelScope.launch {
            settings.noir.drop(1).collect {
                val kinds = repository.sourceKinds
                _state.update { s -> s.copy(sources = kinds, scope = s.scope.filter { it in kinds }.toSet()) }
                reload()
            }
        }
        // Genre chips for the filter sheet; the repository caches the dictionary.
        viewModelScope.launch {
            val tags = runCatching {
                repository.allTags().filter { it.group == "genre" }.sortedBy { it.name.lowercase() }
            }.getOrNull() ?: return@launch
            _state.update { it.copy(tags = tags) }
        }
    }

    private val _openTitle = MutableSharedFlow<Manga>(extraBufferCapacity = 1)

    /** A pasted link to a title: the title it resolved to, ready to open. */
    val openTitle: SharedFlow<Manga> = _openTitle.asSharedFlow()

    fun setQuery(raw: String) {
        // A pasted link to a title on one of the sites opens that title, instead of being searched for.
        val linked = titleIdFromLink(raw)?.takeIf { sourceOf(it) in repository.sourceKinds }
        if (linked != null) {
            _state.update { it.copy(query = raw) }
            viewModelScope.launch {
                val title = try {
                    repository.manga(linked)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                } ?: return@launch // not found (or its source is down): leave the text there to edit
                query.value = ""
                _state.update { it.copy(query = "") }
                _openTitle.emit(title)
            }
            return
        }
        // A source name typed at the front ("webtoon tower", "@weeb berserk", "pill: berserk") becomes the scope chip.
        // A source that is turned off can't become the scope; its name is just part of the search text.
        val typed = extractSourceToken(raw)?.takeIf { it.kind in repository.sourceKinds }
        val text = typed?.text ?: raw
        _state.update { it.copy(query = text, scope = typed?.let { t -> setOf(t.kind) } ?: it.scope) }
        query.value = text.trim()
        if (typed != null) reload()
    }

    /** Limit the search to these sources (empty = all). */
    fun removeFromHistory(query: String) = searchHistory.remove(query)

    fun clearHistory() = searchHistory.clear()

    fun setScope(kinds: Set<SourceKind>) {
        if (kinds == _state.value.scope) return
        _state.update { it.copy(scope = kinds) }
        reload()
    }

    /** Menu taps: a source toggles in or out; picking every source is the same as All. */
    fun toggleScope(kind: SourceKind) {
        val now = _state.value.scope
        val next = if (kind in now) now - kind else now + kind
        setScope(if (next.size == repository.sourceKinds.size) emptySet() else next)
    }

    fun setSort(sort: ExploreSort) {
        if (sort == _state.value.sort) return
        _state.update { it.copy(sort = sort) }
        reload()
    }

    /** Pick a random highly-rated title and hand it to the screen to open. */
    fun surprise() {
        if (_state.value.surprising) return
        _state.update { it.copy(surprising = true) }
        viewModelScope.launch {
            val manga = try {
                repository.surprise()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            _state.update { it.copy(surprising = false, surprise = manga) }
        }
    }

    fun clearSurprise() = _state.update { it.copy(surprise = null) }

    /** Save the filters so the next Explore visit starts the same way, then rerun the search. */
    fun applyFilters(filters: ExploreFilters) {
        if (filters == _state.value.filters) return
        settings.update { it.copy(exploreFilters = filters) }
        _state.update { it.copy(filters = filters) }
        reload()
    }

    fun clearFilters() = applyFilters(ExploreFilters())

    /** Pull to refresh: the same search, asked of the sites again. */
    fun refresh() {
        repository.forgetCaches()
        reload()
    }

    fun reload() {
        job?.cancel()
        job = viewModelScope.launch {
            _state.update { it.copy(loading = true, error = false, endReached = false) }
            try {
                val page = fetch(offset = 0)
                _state.update { it.copy(items = page, loading = false, endReached = page.size < PAGE_SIZE || !dexInScope(it.scope)) }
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
        // Other sources only give a first page, so a search scoped away from MangaDex has nothing more to load.
        if (!dexInScope(s.scope)) {
            _state.update { it.copy(endReached = true) }
            return
        }
        if (s.items.size + PAGE_SIZE > MAX_OFFSET) {
            _state.update { it.copy(endReached = true) } // API caps offset + limit at 10,000
            return
        }
        job = viewModelScope.launch {
            _state.update { it.copy(loadingMore = true) }
            try {
                // Other sources' matches sit on top of page one and don't count toward MangaDex's paging offset.
                val page = fetch(offset = s.items.count { it.source == SourceKind.MangaDex })
                val known = _state.value.items.mapTo(HashSet()) { it.id }
                val fresh = page.filter { it.id !in known }
                _state.update { it.copy(items = (it.items + fresh).mergeDuplicates(), loadingMore = false, endReached = page.size < PAGE_SIZE) }
                loadStats(fresh)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loadingMore = false, endReached = true) }
            }
        }
    }

    private suspend fun fetch(offset: Int): List<Manga> {
        val s = _state.value
        val text = s.query.trim().takeIf { it.isNotEmpty() }
        val order = when (s.sort) {
            ExploreSort.Best -> if (text != null) MangaOrder.Relevance else MangaOrder.FollowedCount
            ExploreSort.Updated -> MangaOrder.LatestUploadedChapter
            ExploreSort.TopRated -> MangaOrder.Rating
            ExploreSort.New -> MangaOrder.CreatedAt
        }
        val f = s.filters
        val query = MangaQuery(
            limit = PAGE_SIZE,
            offset = offset,
            title = text,
            order = order,
            includedTags = f.includedTagIds.toList(),
            excludedTags = f.excludedTagIds.toList(),
            statuses = f.statuses.toList(),
            publicationDemographic = f.demographics.toList(),
            year = f.year,
            contentRatings = f.contentRatings.toList(),
        )
        // MangaDex and every other source are asked at the same time. Other sources' matches sit on top of
        // page one; with no scope they only join a plain search (filters and sort are MangaDex concepts), but
        // a scope that names another source always shows that source. Either side failing never hides what
        // the other found: the screen only errors when nothing answered.
        val scope = s.scope
        val dexOn = dexInScope(scope)
        val others = scope - SourceKind.MangaDex
        val plain = f.isEmpty && s.sort == ExploreSort.Best
        val extrasOn = offset == 0 && when {
            scope.isEmpty() -> text != null && plain
            others.isEmpty() -> false
            else -> !dexOn || plain
        }
        return coroutineScope {
            val extraJob = async {
                if (!extrasOn) return@async emptyList()
                try {
                    val only = others.takeIf { scope.isNotEmpty() }
                    val perSource = if (scope.isEmpty()) 5 else 30
                    if (text != null) repository.searchExtras(text, perSource, only) else repository.browseExtras(others, perSource)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    emptyList()
                }
            }
            val dexJob = async {
                if (!dexOn) return@async Result.success(emptyList<Manga>())
                try {
                    Result.success(repository.search(query))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Result.failure(e)
                }
            }
            val extra = extraJob.await()
            val main = dexJob.await()
            if (main.isFailure && extra.isEmpty()) throw main.exceptionOrNull() ?: IllegalStateException("No results")
            // One card per series, even when several sources carry it.
            (extra + main.getOrDefault(emptyList())).mergeDuplicates()
        }
    }

    private fun dexInScope(scope: Set<SourceKind>) = scope.isEmpty() || SourceKind.MangaDex in scope

    private suspend fun loadStats(items: List<Manga>) {
        val stats = runCatching { repository.statistics(items.map { it.id }) }.getOrNull() ?: return
        _state.update { it.copy(stats = it.stats + stats) }
    }

    private companion object {
        const val PAGE_SIZE = 24
        const val MAX_OFFSET = 10_000
    }
}
