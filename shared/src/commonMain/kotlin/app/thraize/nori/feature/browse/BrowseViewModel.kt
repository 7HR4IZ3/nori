package app.thraize.nori.feature.browse

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.thraize.nori.core.nav.BrowseSpec
import app.thraize.nori.data.FeedKind
import app.thraize.nori.data.MangaRepository
import app.thraize.nori.data.interleave
import app.thraize.nori.data.remote.MangaOrder
import app.thraize.nori.data.remote.MangaQuery
import app.thraize.nori.domain.Manga
import app.thraize.nori.domain.MangaStats
import app.thraize.nori.domain.SourceKind
import app.thraize.nori.domain.sourceOf
import app.thraize.nori.feature.explore.ExploreSort
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class BrowseUi(
    val items: List<Manga> = emptyList(),
    val stats: Map<String, MangaStats> = emptyMap(),
    val sort: ExploreSort = ExploreSort.Best,
    /** Sources the list is limited to; empty means all of them (the default). */
    val scope: Set<SourceKind> = emptySet(),
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val error: Boolean = false,
    val endReached: Boolean = false,
)

/**
 * Any list that keeps loading as you scroll: a tag across every source, one source, or a Home / title-page row.
 * Each source pages on its own; a page asks all the sources in scope at once and mixes what comes back, so no
 * source hides behind another.
 */
class BrowseViewModel(
    private val spec: BrowseSpec,
    private val repository: MangaRepository,
) : ViewModel() {
    /** Where the titles come from: a genre, or the popular / newest feed (optionally fixed to a sort and some sources). */
    private class Feed(
        val genre: String?,
        val dexTagId: String?,
        val kinds: Set<SourceKind>?,
        val fixedSort: ExploreSort?,
        /** MangaDex author id, for "more by this author". */
        val authorId: String? = null,
        /** A text search instead of a feed. */
        val search: String? = null,
    )

    private val feed: Feed? = when (spec) {
        is BrowseSpec.Tag -> Feed(spec.name, spec.tagId, null, null)
        is BrowseSpec.Source -> Feed(null, null, setOf(spec.kind), null)
        // Only MangaDex knows its authors by id.
        is BrowseSpec.Author -> Feed(null, null, setOf(SourceKind.MangaDex), null, authorId = spec.id)
        is BrowseSpec.Search -> Feed(null, null, null, null, search = spec.query)
        is BrowseSpec.Section -> spec.like?.let { Feed(it.name, it.tagId, null, null) } ?: when {
            spec.id == "trending" -> Feed(null, null, null, ExploreSort.Best)
            spec.id == "updated" -> Feed(null, null, null, ExploreSort.Updated)
            // Only MangaDex has a feed of brand-new series.
            spec.id == "new" -> Feed(null, null, setOf(SourceKind.MangaDex), ExploreSort.New)
            spec.id == "top" -> Feed(null, null, null, ExploreSort.TopRated)
            else -> null // a personal row (Continue reading, For you ...): just what it holds
        }
    }

    private val excluded: String? = (spec as? BrowseSpec.Section)?.exclude

    /** The sources this list can show, for the picker at the top right (hidden when there is only one). */
    val sources: List<SourceKind> = repository.sourceKinds.filter { feed?.kinds?.contains(it) != false }

    /** The sort chips: MangaDex can sort four ways; a rail's own feed has a fixed order. */
    val sorts: List<ExploreSort> = when {
        spec is BrowseSpec.Section || spec is BrowseSpec.Search -> emptyList()
        spec is BrowseSpec.Source && spec.kind != SourceKind.MangaDex -> listOf(ExploreSort.Best, ExploreSort.Updated)
        else -> ExploreSort.entries
    }

    private val _state = MutableStateFlow(BrowseUi())
    val state: StateFlow<BrowseUi> = _state.asStateFlow()

    private val nextPage = mutableMapOf<SourceKind, Int>()
    private val finished = mutableSetOf<SourceKind>()
    private val seen = mutableSetOf<String>()
    private var job: Job? = null

    private var dexTag: String? = null
    private var dexTagResolved = false

    init {
        reload()
    }

    fun setSort(sort: ExploreSort) {
        if (sort == _state.value.sort) return
        _state.update { it.copy(sort = sort) }
        reload()
    }

    fun setScope(kinds: Set<SourceKind>) {
        if (kinds == _state.value.scope) return
        _state.update { it.copy(scope = kinds) }
        reload()
    }

    /** Menu taps: a source toggles in or out; picking every source is the same as All. */
    fun toggleScope(kind: SourceKind) {
        val now = _state.value.scope
        val next = if (kind in now) now - kind else now + kind
        setScope(if (next.size == sources.size) emptySet() else next)
    }

    /** Pull to refresh: forget what the sources remembered, then start the list over. */
    fun refresh() {
        repository.forgetCaches()
        reload()
    }

    fun reload() {
        job?.cancel()
        nextPage.clear()
        finished.clear()
        seen.clear()
        val scope = _state.value.scope
        // A row opens with the titles it already had (limited to the chosen sources), and more load below them.
        val seed = (spec as? BrowseSpec.Section)?.items.orEmpty()
            .filter { it.id != excluded && (scope.isEmpty() || it.source in scope) }
            .filter { seen.add(it.id) }
        _state.update { it.copy(items = seed, stats = if (seed.isEmpty()) emptyMap() else it.stats, loading = seed.isEmpty(), loadingMore = false, error = false, endReached = false) }
        if (seed.isNotEmpty()) launchStats(seed)
        job = viewModelScope.launch { fetchMore() }
    }

    fun loadMore() {
        val s = _state.value
        if (s.loading || s.loadingMore || s.endReached || s.error) return
        job = viewModelScope.launch { fetchMore() }
    }

    private val Manga.source: SourceKind get() = sourceOf(id)

    private fun activeKinds(): List<SourceKind> {
        val f = feed ?: return emptyList()
        val scope = _state.value.scope
        return sources.filter { it !in finished && (scope.isEmpty() || it in scope) && f.kinds?.contains(it) != false }
    }

    private suspend fun fetchMore() {
        val first = _state.value.items.isEmpty()
        if (activeKinds().isEmpty()) {
            _state.update { it.copy(loading = false, loadingMore = false, endReached = true) }
            return
        }
        _state.update { it.copy(loading = first, loadingMore = !first) }
        var added = 0
        var failed = 0
        var asked = 0
        // A page can hand back only titles already shown (a row's own titles come first): keep going a little for something new.
        var rounds = 0
        while (added == 0 && rounds < MAX_ROUNDS) {
            rounds++
            val kinds = activeKinds()
            if (kinds.isEmpty()) break
            val answers = coroutineScope {
                kinds.map { kind ->
                    async {
                        val page = nextPage[kind] ?: 0
                        try {
                            kind to Result.success(fetch(kind, page))
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            kind to Result.failure(e)
                        }
                    }
                }.awaitAll()
            }
            val lists = mutableListOf<List<Manga>>()
            for ((kind, result) in answers) {
                asked++
                nextPage[kind] = (nextPage[kind] ?: 0) + 1
                val list = result.getOrNull()
                if (list == null) {
                    failed++
                    finished += kind // a source that is down is left out rather than retried on every scroll
                } else {
                    if (list.isEmpty()) finished += kind
                    lists += list
                }
            }
            val fresh = interleave(lists).filter { it.id != excluded && seen.add(it.id) }
            added += fresh.size
            if (fresh.isNotEmpty()) {
                _state.update { it.copy(items = it.items + fresh) }
                launchStats(fresh)
            }
        }
        val s = _state.value
        _state.update {
            it.copy(
                loading = false,
                loadingMore = false,
                error = s.items.isEmpty() && asked > 0 && failed == asked,
                endReached = activeKinds().isEmpty(),
            )
        }
    }

    private suspend fun fetch(kind: SourceKind, page: Int): List<Manga> {
        val f = feed ?: return emptyList()
        val sort = f.fixedSort ?: _state.value.sort
        f.search?.let { text ->
            if (kind == SourceKind.MangaDex) {
                return repository.search(MangaQuery(limit = DEX_PAGE, offset = page * DEX_PAGE, title = text))
            }
            // The other sources answer a search with their one best page.
            return if (page == 0) repository.searchExtras(text, EXTRA_PAGE, only = setOf(kind)) else emptyList()
        }
        if (kind == SourceKind.MangaDex) {
            val tags = if (f.genre != null) listOf(dexTagId(f) ?: return emptyList()) else emptyList()
            if ((page + 1) * DEX_PAGE > MAX_OFFSET) return emptyList()
            val order = when (sort) {
                ExploreSort.Best -> MangaOrder.FollowedCount
                ExploreSort.Updated -> MangaOrder.LatestUploadedChapter
                ExploreSort.TopRated -> MangaOrder.Rating
                ExploreSort.New -> MangaOrder.CreatedAt
            }
            return repository.search(
                MangaQuery(limit = DEX_PAGE, offset = page * DEX_PAGE, order = order, includedTags = tags, authorOrArtist = f.authorId),
            )
        }
        return if (f.genre != null) {
            repository.extraPage(kind, FeedKind.Genre, f.genre, page, EXTRA_PAGE)
        } else {
            repository.extraPage(kind, if (sort == ExploreSort.Best || sort == ExploreSort.TopRated) FeedKind.Popular else FeedKind.Latest, null, page, EXTRA_PAGE)
        }
    }

    /** MangaDex's id for the tag: the one the title carried, or found by the tag's name (a tag from another source has no MangaDex id). */
    private suspend fun dexTagId(f: Feed): String? {
        if (dexTagResolved) return dexTag
        val given = f.dexTagId?.takeIf { sourceOf(it) == SourceKind.MangaDex }
        dexTag = given ?: runCatching { repository.allTags() }.getOrNull()
            ?.firstOrNull { it.name.key() == f.genre.orEmpty().key() }?.id
        dexTagResolved = true
        return dexTag
    }

    private fun String.key() = lowercase().replace("-", "").replace(" ", "")

    private fun launchStats(items: List<Manga>) {
        viewModelScope.launch {
            val stats = runCatching { repository.statistics(items.map { it.id }) }.getOrNull() ?: return@launch
            _state.update { it.copy(stats = it.stats + stats) }
        }
    }

    private companion object {
        const val DEX_PAGE = 24
        const val EXTRA_PAGE = 30
        const val MAX_OFFSET = 10_000
        const val MAX_ROUNDS = 3
    }
}
