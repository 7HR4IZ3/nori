package app.thraize.nori.feature.updates

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.thraize.nori.data.LibraryStore
import app.thraize.nori.data.MangaRepository
import app.thraize.nori.data.Settings
import app.thraize.nori.data.downloads.DownloadManager
import app.thraize.nori.domain.Chapter
import app.thraize.nori.domain.Manga
import app.thraize.nori.domain.source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil

data class UpdateItem(
    val manga: Manga,
    val chapter: Chapter,
    val isNew: Boolean,
)

/** One story and its recent chapters, newest first. */
data class UpdateGroup(val manga: Manga, val chapters: List<UpdateItem>) {
    val newest: UpdateItem get() = chapters.first()
    val newCount: Int get() = chapters.count { it.isNew }
}

/** Stories whose newest chapter landed in the same period ("Today", "Yesterday", ...). */
data class UpdateSection(val label: String, val groups: List<UpdateGroup>)

/**
 * Folds the flat feed into one entry per story (a story with four fresh chapters is one card, not four
 * rows), ordered by each story's newest chapter and filed under a day-based heading.
 */
fun groupUpdates(items: List<UpdateItem>, today: LocalDate): List<UpdateSection> {
    val groups = items
        .groupBy { it.manga.id }
        .values
        .map { chapters -> UpdateGroup(chapters.first().manga, chapters.sortedByDescending { it.chapter.publishedAt.orEmpty() }) }
        .sortedByDescending { it.newest.chapter.publishedAt.orEmpty() }

    fun label(group: UpdateGroup): String {
        val date = group.newest.chapter.publishedAt?.take(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: return "Earlier"
        return when (val days = date.daysUntil(today)) {
            in Int.MIN_VALUE..0 -> "Today"
            1 -> "Yesterday"
            in 2..6 -> "This week"
            else -> if (days < 31) "This month" else "Earlier"
        }
    }
    return groups.groupBy(::label).map { (label, g) -> UpdateSection(label, g) }
}

data class UpdatesUi(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val error: Boolean = false,
    val items: List<UpdateItem> = emptyList(),
    val emptyLibrary: Boolean = false,
    val hasNew: Boolean = false,
)

/**
 * Recent chapters across the user's shelf. One batched `/chapter` request covers the whole
 * library; the "new" watermark is the newest chapter the user has acknowledged.
 */
class UpdatesViewModel(
    private val repository: MangaRepository,
    private val library: LibraryStore,
    private val downloads: DownloadManager,
    private val settings: Settings,
) : ViewModel() {
    private val _state = MutableStateFlow(UpdatesUi())
    val state: StateFlow<UpdatesUi> = _state.asStateFlow()

    private var job: Job? = null

    init {
        load()
        viewModelScope.launch { library.items.drop(1).collect { load(silent = true) } }
        viewModelScope.launch { downloads.saved.drop(1).collect { load(silent = true) } }
        // Language and mature-content choices change which chapters exist for a title.
        viewModelScope.launch {
            settings.data
                .map { Triple(it.languages, it.matureEnabled, it.noir) }
                .distinctUntilChanged()
                .drop(1)
                .collect { load(silent = true) }
        }
    }

    fun refresh() {
        repository.forgetCaches()
        load()
    }

    fun markAllSeen() {
        val newest = _state.value.items.mapNotNull { it.chapter.publishedAt }.maxOrNull()
            ?: return
        settings.update { it.copy(updatesSeenAt = newest) }
        _state.update { s -> s.copy(items = s.items.map { it.copy(isNew = false) }, hasNew = false) }
    }

    private fun load(silent: Boolean = false) {
        job?.cancel()
        job = viewModelScope.launch {
            // Muted sources (You > Sources) stay out of Updates.
            val muted = settings.current.mutedSources
            val shelf = (library.items.value + downloads.saved.value.values.map { it.manga })
                .distinctBy { it.id }
                .filter { it.source.name !in muted && it.id !in settings.current.mutedTitles && settings.isVisible(it.id) }
            _state.update {
                it.copy(
                    loading = if (silent) it.loading else true,
                    refreshing = silent && it.items.isNotEmpty(),
                    error = false,
                    emptyLibrary = shelf.isEmpty(),
                )
            }
            if (shelf.isEmpty()) {
                _state.update { it.copy(loading = false, refreshing = false, items = emptyList(), hasNew = false) }
                return@launch
            }
            try {
                // Several groups often upload the same chapter: keep the newest version of each number.
                val chapters = repository.recentChapters(shelf.map { it.id })
                    .distinctBy { Triple(it.mangaId, it.volume, it.number) }
                val byId = shelf.associateBy { it.id }
                val seenAt = settings.current.updatesSeenAt

                // First visit: start the watermark at the newest chapter so nothing looks unread.
                if (seenAt == null) {
                    chapters.mapNotNull { it.publishedAt }.maxOrNull()?.let { newest ->
                        settings.update { it.copy(updatesSeenAt = newest) }
                    }
                }

                val items = chapters.mapNotNull { chapter ->
                    byId[chapter.mangaId]?.let { manga ->
                        UpdateItem(
                            manga = manga,
                            chapter = chapter,
                            isNew = seenAt != null && chapter.publishedAt != null && chapter.publishedAt > seenAt,
                        )
                    }
                }
                _state.update {
                    it.copy(
                        loading = false,
                        refreshing = false,
                        error = false,
                        items = items,
                        hasNew = items.any { item -> item.isNew },
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, refreshing = false, error = it.items.isEmpty()) }
            }
        }
    }
}
