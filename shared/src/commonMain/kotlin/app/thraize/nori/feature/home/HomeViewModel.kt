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
import app.thraize.nori.data.cadenceOf
import app.thraize.nori.data.today
import app.thraize.nori.data.interleave
import app.thraize.nori.data.mergeDuplicates
import app.thraize.nori.data.remote.MangaOrder
import app.thraize.nori.data.remote.MangaQuery
import app.thraize.nori.data.source.SourceState
import app.thraize.nori.domain.Chapter
import app.thraize.nori.domain.Manga
import app.thraize.nori.domain.MangaStatus
import app.thraize.nori.domain.MangaStats
import app.thraize.nori.domain.MangaTag
import app.thraize.nori.domain.SourceKind
import app.thraize.nori.domain.isMangaDexTag
import app.thraize.nori.domain.source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One horizontal row of titles on Home. [id] is both the list key and what decides its tint. */
data class Rail(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val items: List<Manga>,
)

/** One tap target in a chip strip: a source (opens everything it has) or a genre (opens it across every source). */
data class HomeChip(
    val key: String,
    val label: String,
    val source: SourceKind? = null,
    val tag: MangaTag? = null,
)

/** A story from the shelf with chapters you have not seen: its newest one, and how many are new. */
data class NewChapter(val manga: Manga, val chapter: Chapter, val count: Int)

/** What Home is made of, top to bottom. */
sealed interface HomeSection {
    val id: String
}

data class RailSection(val rail: Rail) : HomeSection {
    override val id: String get() = rail.id
}

/** A strip of chips under a heading, for things that are better picked than scrolled (sources, genres). */
data class ChipsSection(
    override val id: String,
    val label: String,
    val icon: ImageVector,
    val chips: List<HomeChip>,
) : HomeSection

data class NewChaptersSection(val items: List<NewChapter>) : HomeSection {
    override val id: String get() = "newchapters"
}

data class HomeUiState(
    val loading: Boolean = true,
    val error: Boolean = false,
    /** The Trending carousel: for a first visit. Someone with a reading history starts on their own rows instead. */
    val hero: List<Manga> = emptyList(),
    val sections: List<HomeSection> = emptyList(),
    val stats: Map<String, MangaStats> = emptyMap(),
)

/**
 * Home, top to bottom:
 *
 * - **For you** (from what you read and keep): Continue reading, New chapters for you, Because you read X.
 * - **Discover** (every source mixed): Trending, Recently updated, New.
 * - **Browse**: Sources and Genres as chip strips, then your two top genres as rows.
 * - **Charts**, lower down: Top rated, Complete series.
 */
@OptIn(FlowPreview::class)
class HomeViewModel(
    private val repository: MangaRepository,
    private val settings: Settings,
    private val library: LibraryStore,
    private val progress: ProgressStore,
    private val downloads: DownloadManager,
    private val recent: RecentStore,
) : ViewModel() {
    private val _state = MutableStateFlow(HomeUiState())

    /** Chapters you have not seen yet, from the stories you keep. Updated on its own, since reading or "mark all seen" changes it. */
    private val newChapters = MutableStateFlow<List<NewChapter>>(emptyList())

    /** Library stories whose next chapter is due today, going by how often they usually come out. */
    private val comingToday = MutableStateFlow<List<Manga>>(emptyList())

    val state: StateFlow<HomeUiState> = combine(_state, newChapters, comingToday) { s, fresh, coming ->
        val lead = buildList<HomeSection> {
            if (fresh.isNotEmpty()) add(NewChaptersSection(fresh))
            if (coming.isNotEmpty()) add(RailSection(Rail("expected", "Expected today", NoriIcons.Clock, coming)))
        }
        if (lead.isEmpty()) s else s.copy(sections = s.sections.withLeadRows(lead))
    }.stateIn(viewModelScope, SharingStarted.Eagerly, HomeUiState())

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
        // "Mark all seen" on the Updates tab, and finishing a chapter, change what is new: just that row follows.
        viewModelScope.launch {
            settings.data.map { it.updatesSeenAt }.distinctUntilChanged().drop(1).collect { refreshNewChapters() }
        }
        viewModelScope.launch {
            progress.progress.map { all -> all.values.sumOf { it.readChapterIds.size } }.distinctUntilChanged().drop(1)
                .debounce(1_500).collect { refreshNewChapters() }
        }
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
        var continueRail: Rail? = null
        var because: Rail? = null
        var genreChips: ChipsSection? = null
        var genreRows: List<Rail> = emptyList()

        /** Has a reading history: starts on their own rows, so no Trending hero. Decided up front so the page never jumps. */
        var returning: Boolean = false
    }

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

    /**
     * Every request runs at once and each one lands on screen the moment it answers, so Home paints with
     * the fastest source instead of waiting for the slowest. A source that fails or is slow only leaves
     * its own rows out (the repository also gives up on a slow source after a few seconds).
     */
    fun load() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.update { it.copy(loading = true, error = false) }
            val got = Sections()
            val kinds = repository.extraKinds
            got.returning = progress.progress.value.keys.any { settings.isVisible(it) }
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
                val trendingRail = rail("trending", "Trending now", NoriIcons.Flame, trending)
                val updatedRail = rail("updated", "Recently updated", NoriIcons.Clock, updated)
                val newRail = rail("new", "New", NoriIcons.Sparkle, got.fresh)
                val topRail = rail("top", "Top rated", NoriIcons.Star, topMix(got, kinds))
                val completedRail = rail("completed", "Complete series", NoriIcons.Check, completed)

                val hero = if (got.returning) emptyList() else trending.take(8)
                val anything = listOfNotNull(trendingRail, updatedRail, newRail, topRail, completedRail, got.continueRail, got.because)
                if (hero.isEmpty() && anything.isEmpty()) return

                val sections = buildList<HomeSection> {
                    // For you
                    got.continueRail?.let { add(RailSection(it)) }
                    got.because?.let { add(RailSection(it)) }
                    // Discover
                    trendingRail?.let { add(RailSection(it)) }
                    updatedRail?.let { add(RailSection(it)) }
                    newRail?.let { add(RailSection(it)) }
                    // Browse
                    sourceChips()?.let { add(it) }
                    got.genreChips?.let { add(it) }
                    got.genreRows.forEach { add(RailSection(it)) }
                    // Charts
                    topRail?.let { add(RailSection(it)) }
                    completedRail?.let { add(RailSection(it)) }
                }
                published = true
                _state.update { it.copy(loading = false, error = false, hero = hero, sections = sections) }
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

                // The rows that are about you come from local history first and appear as soon as that is read; the rest
                // (what to read next, the genres) search the sites and slot in as they arrive, holding nothing up.
                launch {
                    val me = attempt { personal() } ?: return@launch
                    got.continueRail = me.continueRail
                    publish()
                    loadStats(me.continueRail?.items.orEmpty())
                    launch { refreshNewChapters() }
                    launch {
                        got.because = attempt { because(me) }
                        publish()
                        loadStats(got.because?.items.orEmpty())
                    }
                    launch {
                        val genres = attempt { genres(me) } ?: return@launch
                        got.genreChips = genres.chips
                        got.genreRows = genres.rows
                        publish()
                        loadStats(genres.rows.flatMap { it.items })
                    }
                }
            }
            if (!published) _state.update { it.copy(loading = false, error = true) }
        }
    }

    /** One chip per source that is on (Noir mode's included), MangaDex first; each opens everything that source has. */
    private fun sourceChips(): ChipsSection? {
        val kinds = repository.sourceKinds
        if (kinds.size < 2) return null
        return ChipsSection("sources", "Sources", NoriIcons.Library, kinds.map { HomeChip("source:${it.name}", it.title, source = it) })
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

    // region For you

    /** What the user keeps, reads and saves, read once and shared by the personal rows. */
    private class Personal(
        val seeds: List<Manga>,
        val continueItems: List<Manga>,
        val continueRail: Rail?,
        /** MangaDex tag ids the user's titles carry, most common first. */
        val favouriteTags: List<String>,
    )

    private fun shelf(): List<Manga> =
        (library.items.value + downloads.saved.value.values.map { it.manga }).distinctBy { it.id }.filter { settings.isVisible(it.id) }

    /**
     * Continue reading: titles with saved progress, most recent first, then titles opened lately without reading
     * anything (easy to get back to), all in one row.
     */
    private suspend fun personal(): Personal {
        val shelf = shelf()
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
        val viewedItems = recent.items.value.filter { it.id !in continueIds && settings.isVisible(it.id) }.take(6)

        val rail = when {
            continueItems.isNotEmpty() -> rail("continue", "Continue reading", NoriIcons.Play, continueItems + viewedItems)
            viewedItems.isNotEmpty() -> rail("viewed", "Recently viewed", NoriIcons.Clock, viewedItems)
            else -> null
        }
        val favouriteTags = seeds.flatMap { it.tags }
            // MANGA Plus genres aren't MangaDex tags, so they can't seed MangaDex searches.
            .filter { it.group.equals("genre", ignoreCase = true) && it.isMangaDexTag }
            .groupingBy { it.id }
            .eachCount()
            .entries.sortedByDescending { it.value }
            .map { it.key }
        return Personal(seeds, continueItems, rail, favouriteTags)
    }

    /** Recomputes "New chapters for you" on its own (a mark-all-seen or a finished chapter changes it, not the rest of Home). */
    private fun refreshNewChapters() {
        viewModelScope.launch {
            val found = attempt { freshChapters() }
            newChapters.value = found?.first.orEmpty()
            comingToday.value = found?.second.orEmpty()
        }
    }

    /**
     * Stories on the shelf with chapters newer than the Updates tab's "seen" mark that you have not read. It looks at the
     * dozen stories you read most recently and uses the same chapter feeds as the Updates tab, which keeps them for a
     * while, so this costs next to nothing once Updates (or an earlier Home load) has asked.
     */
    private suspend fun freshChapters(): Pair<List<NewChapter>, List<Manga>> {
        val muted = settings.current.mutedSources
        val all = progress.progress.value
        val titles = shelf()
            .filter { it.source.name !in muted && it.id !in settings.current.mutedTitles }
            .sortedByDescending { all[it.id]?.sequence ?: -1L }
            .take(NEW_CHAPTER_TITLES)
        if (titles.isEmpty()) return emptyList<NewChapter>() to emptyList()
        val byId = titles.associateBy { it.id }
        val recent = repository.recentChapters(titles.map { it.id }).distinctBy { Triple(it.mangaId, it.volume, it.number) }

        // Due today: from the dates of the chapters just fetched (no extra requests). Finished stories never are.
        val today = today()
        val due = recent.groupBy { it.mangaId }
            .mapNotNull { (id, list) ->
                val manga = byId[id]?.takeIf { it.status != MangaStatus.Completed && it.status != MangaStatus.Cancelled } ?: return@mapNotNull null
                manga.takeIf { cadenceOf(list.map { it.publishedAt }, today)?.isDueToday(today) == true }
            }

        // Until the Updates tab has been opened once there is no "seen" mark, so nothing counts as new yet.
        val seenAt = settings.current.updatesSeenAt ?: return emptyList<NewChapter>() to due
        val chapters = recent.filter { ch ->
            val published = ch.publishedAt
            published != null && published > seenAt && ch.id !in all[ch.mangaId]?.readChapterIds.orEmpty()
        }
        val fresh = chapters.groupBy { it.mangaId }
            .mapNotNull { (id, list) ->
                val manga = byId[id] ?: return@mapNotNull null
                val newest = list.maxByOrNull { it.publishedAt.orEmpty() } ?: return@mapNotNull null
                NewChapter(manga, newest, list.size)
            }
            .sortedByDescending { it.chapter.publishedAt.orEmpty() }
            .take(12)
        return fresh to due
    }

    /** "Because you read X": the most recent series the user picked up, used as a taste seed. */
    private suspend fun because(me: Personal): Rail? {
        val seed = me.continueItems.firstOrNull() ?: me.seeds.firstOrNull() ?: return null
        val ids = (seed.tags.filter { it.group == "genre" } + seed.tags.filterNot { it.group == "genre" })
            .filter { it.isMangaDexTag }
            .take(3)
            .map { it.id }
        if (ids.isEmpty()) return null
        val md = attempt { repository.search(MangaQuery(limit = 12, order = MangaOrder.FollowedCount, includedTags = ids)) }.orEmpty()
        val items = mixGenre(md, seed.tags.firstOrNull { it.group == "genre" }?.name).filter { it.id != seed.id }.take(12)
        return items.takeIf { it.isNotEmpty() }
            ?.let { Rail("because:${seed.id}", "Because you read ${seed.title}", NoriIcons.Sparkle, it) }
    }

    // endregion

    // region Browse

    private class Genres(val chips: ChipsSection?, val rows: List<Rail>)

    /**
     * Every genre as a chip (the user's own favourites first, then the usual ones), and the user's top two as rows. Only
     * those two mix in the other sources, which keeps the number of requests a Home load makes down.
     */
    private suspend fun genres(me: Personal): Genres {
        val tags = attempt { repository.allTags() }.orEmpty()
        val genres = tags.filter { it.group == "genre" }
        if (genres.isEmpty()) return Genres(null, emptyList())
        val byKey = genres.associateBy { it.name.tagKey() }
        val favourites = me.favouriteTags.mapNotNull { id -> genres.firstOrNull { it.id == id } }
        val picks = GenrePicks.mapNotNull { byKey[it.tagKey()] }
        val ordered = (favourites + picks + genres.sortedBy { it.name }).distinctBy { it.id }
        val chips = ChipsSection(
            "genres", "Genres", NoriIcons.Leaf,
            ordered.take(MAX_GENRE_CHIPS).map { HomeChip("genre:${it.id}", it.name, tag = it) },
        )
        val rowTags = (favourites + picks).distinctBy { it.id }.take(2)
        val rows = coroutineScope {
            rowTags.map { tag -> async { tag to mixGenre(searchTag(tag), tag.name) } }.map { it.await() }
        }
            .filter { (_, items) -> items.isNotEmpty() }
            .map { (tag, items) -> Rail("genre:${tag.id}", tag.name, NoriIcons.Leaf, items) }
        return Genres(chips, rows)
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

    // endregion

    private companion object {
        /** Below this many scored titles there is nothing meaningful to rank, so the row stays a plain mix. */
        const val MIN_RATED_FOR_RANKING = 6

        /** How many of the stories read most recently are checked for chapters you have not seen. */
        const val NEW_CHAPTER_TITLES = 12

        const val MAX_GENRE_CHIPS = 26

        /** The usual genres, after the user's own favourites. */
        val GenrePicks = listOf(
            "Romance", "Action", "Fantasy", "Comedy", "Drama", "Slice of Life", "Mystery", "Horror", "Sports",
        )
    }
}

/** "New chapters for you" and "Expected today" go right after the personal rows that lead Home (Continue reading), before anything else. */
internal fun List<HomeSection>.withLeadRows(rows: List<HomeSection>): List<HomeSection> {
    val leading = setOf("continue", "viewed")
    val at = indexOfFirst { it.id !in leading }.let { if (it < 0) size else it }
    return take(at) + rows + drop(at)
}
