package app.thraize.nori.feature.home

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.thraize.nori.core.ui.icons.NoriIcons
import app.thraize.nori.data.LibraryStore
import app.thraize.nori.data.MangaRepository
import app.thraize.nori.data.ProgressStore
import app.thraize.nori.data.RecentStore
import app.thraize.nori.data.Settings
import app.thraize.nori.data.downloads.DownloadManager
import app.thraize.nori.data.interleave
import app.thraize.nori.data.mergeDuplicates
import app.thraize.nori.data.remote.MangaOrder
import app.thraize.nori.data.remote.MangaQuery
import app.thraize.nori.domain.Manga
import app.thraize.nori.domain.MangaStatus
import app.thraize.nori.domain.MangaStats
import app.thraize.nori.domain.MangaTag
import app.thraize.nori.domain.SourceKind
import app.thraize.nori.domain.isMangaDexTag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import app.thraize.nori.data.source.SourceState
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One horizontal row on Home. [id] is both the list key and what decides its tint. */
data class Rail(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val items: List<Manga>,
)

data class HomeUiState(
    val loading: Boolean = true,
    val error: Boolean = false,
    val hero: List<Manga> = emptyList(),
    val rails: List<Rail> = emptyList(),
    val stats: Map<String, MangaStats> = emptyMap(),
)

class HomeViewModel(
    private val repository: MangaRepository,
    private val settings: Settings,
    private val library: LibraryStore,
    private val progress: ProgressStore,
    private val downloads: DownloadManager,
    private val recent: RecentStore,
) : ViewModel() {
    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    private var loadJob: Job? = null

    /** Sources that failed their last call, in display order, for the one-line strip. */
    val offlineSources: StateFlow<List<SourceKind>> = combine(repository.sourceStatus, settings.noir) { all, _ ->
        // Health is remembered per source, so a source Noir mode has since removed must not keep showing up here.
        val on = repository.sourceKinds
        all.filter { (kind, status) -> kind in on && status.state == SourceState.Offline }.keys.sortedBy { it.ordinal }
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        load()
        // Re-query when the 18+ opt-in changes.
        viewModelScope.launch { settings.matureEnabled.drop(1).collect { load() } }
        // Noir mode adds or removes whole sources.
        viewModelScope.launch { settings.noir.drop(1).collect { load() } }
        // Suggestions follow the shelf, so refresh when the user adds or removes a title.
        viewModelScope.launch { library.items.drop(1).collect { load() } }
    }

    /** What each request has brought back so far; Home shows whatever has arrived and fills in the rest. */
    private class Sections {
        var popular: List<Manga> = emptyList()
        var fresh: List<Manga> = emptyList()
        var updated: List<Manga> = emptyList()
        var top: List<Manga> = emptyList()
        var completed: List<Manga> = emptyList()
        val others = mutableMapOf<SourceKind, List<Manga>>()
        val othersLatest = mutableMapOf<SourceKind, List<Manga>>()
        var leading: List<Rail> = emptyList()
        var trailing: List<Rail> = emptyList()
    }

    /**
     * Every request runs at once and each one lands on screen the moment it answers, so Home paints with
     * the fastest source instead of waiting for the slowest. A source that fails or is slow only leaves
     * its own rows out (the repository also gives up on a slow source after a few seconds).
     */
    /** The Retry strip: forget recent failures so sources that just failed are asked again, then reload. */
    fun retry() {
        repository.retrySources()
        load()
    }

    /** Pull to refresh: forget what the sources remembered, then load everything again. */
    fun refresh() {
        repository.forgetCaches()
        load()
    }

    fun load() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.update { it.copy(loading = true, error = false) }
            val got = Sections()
            val kinds = repository.extraKinds
            var published = false

            fun publish() {
                // Trending mixes every source, one title from each in turn, so no source hides behind another.
                val trending = interleave(listOf(got.popular) + kinds.map { got.others[it].orEmpty() }).mergeDuplicates().take(24)
                // Every generic row mixes all sources, one title from each in turn. "New" stays MangaDex's: no other
                // source has a feed of brand-new series.
                val updated = interleave(listOf(got.updated) + kinds.map { got.othersLatest[it].orEmpty() }).take(24)
                val completed = interleave(
                    listOf(got.completed) + kinds.map { k ->
                        (got.others[k].orEmpty() + got.othersLatest[k].orEmpty()).filter { it.status == MangaStatus.Completed }.distinctBy { it.id }
                    },
                ).take(24)
                val curated = listOfNotNull(
                    rail("trending", "Trending now", NoriIcons.Flame, trending),
                    rail("new", "New", NoriIcons.Sparkle, got.fresh),
                    rail("updated", "Recently updated", NoriIcons.Clock, updated),
                    rail("top", "Top rated", NoriIcons.Star, topMix(got, kinds)),
                    rail("completed", "Complete series", NoriIcons.Check, completed),
                ) + kinds.mapNotNull { kind -> rail("source:${kind.name}", "On ${kind.title}", NoriIcons.Sparkle, got.others[kind].orEmpty()) }
                val hero = trending.take(8)
                if (hero.isEmpty() && curated.isEmpty()) return
                published = true
                _state.update { it.copy(loading = false, error = false, hero = hero, rails = got.leading + curated + got.trailing) }
            }

            coroutineScope {
                fun section(fetch: suspend () -> List<Manga>, assign: (List<Manga>) -> Unit) = launch {
                    val items = attempt(fetch).orEmpty()
                    assign(items)
                    publish()
                    loadStats(items)
                    publish() // ratings just arrived: "Top rated" re-ranks itself
                }
                section({ repository.popular(20) }) { got.popular = it }
                section({ repository.newReleases() }) { got.fresh = it }
                section({ repository.latestUpdates() }) { got.updated = it }
                section({ repository.topRated() }) { got.top = it }
                section({ repository.search(MangaQuery(limit = 15, order = MangaOrder.Rating, statuses = listOf("completed"))) }) {
                    got.completed = it
                }
                kinds.forEach { kind ->
                    section({ repository.popularFrom(kind, 15) }) { got.others[kind] = it }
                    section({ repository.latestFrom(kind, 15) }) { got.othersLatest[kind] = it }
                }

                // Personal and genre rows need the tag dictionary and local history; they arrive when ready
                // and slot around the core rows without holding anything up.
                launch {
                    val extras = attempt { discovery() } ?: return@launch
                    if (extras.isEmpty) return@launch
                    got.leading = extras.leading
                    got.trailing = extras.trailing
                    publish()
                    loadStats(extras.allItems)
                }
            }
            if (!published) _state.update { it.copy(loading = false, error = true) }
        }
    }

    /**
     * "Top rated" across sources: MangaDex's top list plus what the other sources are showing, ranked by
     * community score (MangaDex's own, AniList's for the rest) once scores are in. Until then it is simply mixed.
     */
    private fun topMix(got: Sections, kinds: List<SourceKind>): List<Manga> {
        val pool = (got.top + kinds.flatMap { got.others[it].orEmpty() }).distinctBy { it.id }
        val ratings = _state.value.stats
        val rated = pool.filter { ratings[it.id]?.rating != null }
        if (rated.size < MIN_RATED_FOR_RANKING) return interleave(listOf(got.top) + kinds.map { got.others[it].orEmpty() }).take(15)
        return rated.sortedByDescending { ratings.getValue(it.id).rating ?: 0.0 }.take(15)
    }

    private fun rail(id: String, label: String, icon: ImageVector, items: List<Manga>): Rail? =
        items.mergeDuplicates().takeIf { it.isNotEmpty() }?.let { Rail(id, label, icon, it) }

    private suspend fun loadStats(items: List<Manga>) {
        if (items.isEmpty()) return
        val stats = attempt { repository.statistics(items.map { it.id }) } ?: return
        _state.update { it.copy(stats = it.stats + stats) }
    }

    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private class Discovery(
        val leading: List<Rail> = emptyList(),
        val trailing: List<Rail> = emptyList(),
    ) {
        val isEmpty: Boolean get() = leading.isEmpty() && trailing.isEmpty()
        val allItems: List<Manga> get() = (leading + trailing).flatMap { it.items }
    }

    /**
     * Home's personal rows, built from what the user keeps, reads and saves:
     * - Continue reading: titles with saved progress, most recent first.
     * - For you: popular titles sharing the user's most-read genre.
     * - Genre, format and theme rows from MangaDex's tag dictionary.
     */
    private suspend fun discovery(): Discovery {
        val shelf = (library.items.value + downloads.saved.value.values.map { it.manga }).distinctBy { it.id }
            .filter { settings.isVisible(it.id) }
        val known = shelf.associateBy { it.id }
        val history = progress.progress.value.entries.filter { settings.isVisible(it.key) }.sortedByDescending { it.value.sequence }

        // Titles read but not kept or downloaded: look them up once so their tags count too.
        val viewed = history.map { it.key }
            .filterNot { it in known }
            .take(4)
            .mapNotNull { id -> attempt { repository.manga(id) } }
        val seeds = shelf + viewed

        val continueItems = history
            .mapNotNull { entry -> known[entry.key] ?: viewed.firstOrNull { it.id == entry.key } }
            .distinctBy { it.id }
            .take(10)

        val continueIds = continueItems.mapTo(HashSet()) { it.id }
        val viewedItems = recent.items.value.filter { it.id !in continueIds && settings.isVisible(it.id) }.take(12)
        val leading = buildList {
            if (continueItems.isNotEmpty()) add(Rail("continue", "Continue reading", NoriIcons.Play, continueItems))
            // Titles opened lately, even if nothing was read: easy to get back to.
            if (viewedItems.isNotEmpty()) add(Rail("viewed", "Recently viewed", NoriIcons.Clock, viewedItems))
        }

        val tags = attempt { repository.allTags() }.orEmpty()
        val genres = tags.filter { it.group == "genre" }
        val favouriteTags = seeds.flatMap { it.tags }
            // MANGA Plus genres aren't MangaDex tags, so they can't seed MangaDex searches.
            .filter { it.group.equals("genre", ignoreCase = true) && it.isMangaDexTag }
            .groupingBy { it.id }
            .eachCount()
            .entries.sortedByDescending { it.value }
            .map { it.key }

        // Genre rows: the user's other favourites first, then a reliable spread.
        val genreIds = (
            favouriteTags.drop(1) +
                GenrePicks.mapNotNull { name -> genres.firstOrNull { it.name.tagKey() == name.tagKey() }?.id }
            ).distinct().take(4)
        val genreTags = genreIds.mapNotNull { id -> genres.firstOrNull { it.id == id } }
        val featureTags = FeaturePicks.mapNotNull { (group, name) ->
            tags.firstOrNull { it.group == group && it.name.tagKey() == name.tagKey() }
        }

        // "Because you read X": the most recent series the user picked up, used as a taste seed.
        val becauseSeed = continueItems.firstOrNull() ?: seeds.firstOrNull()

        return coroutineScope {
            val becauseJob = async {
                val seed = becauseSeed ?: return@async null
                val ids = (seed.tags.filter { it.group == "genre" } + seed.tags.filterNot { it.group == "genre" })
                    .filter { it.isMangaDexTag }
                    .take(3)
                    .map { it.id }
                if (ids.isEmpty()) return@async null
                val md = attempt {
                    repository.search(MangaQuery(limit = 12, order = MangaOrder.FollowedCount, includedTags = ids))
                }.orEmpty()
                val items = mixGenre(md, seed.tags.firstOrNull { it.group == "genre" }?.name).filter { it.id != seed.id }.take(12)
                items.takeIf { it.isNotEmpty() }
                    ?.let { Rail("because:${seed.id}", "Because you read ${seed.title}", NoriIcons.Sparkle, it) }
            }
            val forYouJob = async {
                favouriteTags.take(1).let { ids ->
                    if (ids.isEmpty()) emptyList()
                    else mixGenre(
                        attempt { repository.search(MangaQuery(limit = 15, order = MangaOrder.FollowedCount, includedTags = ids)) }.orEmpty(),
                        genres.firstOrNull { it.id == ids.first() }?.name,
                    )
                }
            }
            val genreJobs = genreTags.map { tag -> async { tag to mixGenre(searchTag(tag), tag.name) } }
            val featureJobs = featureTags.map { tag -> async { tag to searchTag(tag) } }
            val manhwaJob = async {
                val md = attempt {
                    repository.search(MangaQuery(limit = 12, order = MangaOrder.FollowedCount, originalLanguages = listOf("ko")))
                }.orEmpty()
                // WEBTOON's Originals are overwhelmingly Korean, so they belong in this row too.
                val webtoon = if (SourceKind.Webtoon in repository.extraKinds) {
                    attempt { repository.popularFrom(SourceKind.Webtoon, 12) }.orEmpty()
                } else {
                    emptyList()
                }
                interleave(listOf(md, webtoon)).take(18)
            }

            val because = becauseJob.await()
            val forYou = forYouJob.await()
            val genreRows = genreJobs.map { it.await() }
                .filter { (_, items) -> items.isNotEmpty() }
                .map { (tag, items) -> Rail("genre:${tag.id}", tag.name, NoriIcons.Leaf, items) }
            val featureRows = featureJobs.map { it.await() }
                .filter { (_, items) -> items.isNotEmpty() }
                .map { (tag, items) -> Rail("tag:${tag.id}", tag.name, NoriIcons.Dice, items) }
            val manhwa = manhwaJob.await().takeIf { it.isNotEmpty() }
                ?.let { Rail("manhwa", "Manhwa", NoriIcons.Flame, it) }

            Discovery(
                leading = leading + listOfNotNull(
                    because,
                    forYou.takeIf { it.isNotEmpty() }?.let { Rail("foryou", "For you", NoriIcons.Sparkle, it) },
                ),
                trailing = genreRows + featureRows + listOfNotNull(manhwa),
            )
        }
    }

    private suspend fun searchTag(tag: MangaTag): List<Manga> = attempt {
        repository.search(MangaQuery(limit = 12, order = MangaOrder.FollowedCount, includedTags = listOf(tag.id)))
    }.orEmpty()

    private fun String.tagKey() = lowercase().replace("-", "").replace(" ", "")

    /** Mix a genre row: MangaDex's titles for the tag plus every other source's titles of the same genre name. */
    private suspend fun mixGenre(md: List<Manga>, genreName: String?): List<Manga> {
        if (genreName == null) return md
        val others = attempt { repository.extraGenreLists(genreName, 8) }.orEmpty()
        return interleave(listOf(md) + others).take(18)
    }

    private companion object {
        /** Below this many scored titles there is nothing meaningful to rank, so the row stays a plain mix. */
        const val MIN_RATED_FOR_RANKING = 6

        /** Genre rows shown below the main feed, in this order when available. */
        val GenrePicks = listOf(
            "Romance", "Action", "Fantasy", "Comedy", "Drama", "Slice of Life", "Mystery", "Horror", "Sports",
        )

        /** (tag group, name) pairs for the themed rows: formats and award winners. */
        val FeaturePicks = listOf(
            "format" to "Oneshot",
            "theme" to "Award Winning",
            "format" to "Full Color",
        )
    }
}
