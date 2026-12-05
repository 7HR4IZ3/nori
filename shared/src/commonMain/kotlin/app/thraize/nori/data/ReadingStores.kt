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

/** Reader choices remembered for one title (a manhwa in Scroll, a manga in right-to-left Flip...); null = use the default. */
@Serializable
data class TitlePrefs(
    val mode: ReaderMode? = null,
    val direction: ReadingDirection? = null,
    val spread: SpreadMode? = null,
    val axis: SpreadAxis? = null,
    val pairStart: PairStart? = null,
)

@Serializable
data class TitlePrefsData(val byManga: Map<String, TitlePrefs> = emptyMap())

/** The global settings with a title's own reader choices laid over them. */
fun SettingsData.withTitlePrefs(p: TitlePrefs?): SettingsData = if (p == null) this else copy(
    readerMode = p.mode ?: readerMode,
    readingDirection = p.direction ?: readingDirection,
    spreadMode = p.spread ?: spreadMode,
    spreadAxis = p.axis ?: spreadAxis,
    pairStart = p.pairStart ?: pairStart,
)

class TitlePrefsStore(
    private val store: JsonStore<TitlePrefsData>,
    private val app: AppScope,
) {
    private val _data = MutableStateFlow(store.readOrDefault().byManga)
    val prefs: StateFlow<Map<String, TitlePrefs>> = _data.asStateFlow()

    fun reload() { _data.value = store.readOrDefault().byManga }

    fun update(mangaId: String, transform: (TitlePrefs) -> TitlePrefs) {
        _data.update { it + (mangaId to transform(it[mangaId] ?: TitlePrefs())) }
        val snapshot = TitlePrefsData(_data.value)
        app.scope.launch { store.write(snapshot) }
    }
}

@Serializable
data class SearchHistoryData(val items: List<String> = emptyList())

/** The last few searches, newest first. */
class SearchHistoryStore(
    private val store: JsonStore<SearchHistoryData>,
    private val app: AppScope,
) {
    private val _items = MutableStateFlow(store.readOrDefault().items)
    val items: StateFlow<List<String>> = _items.asStateFlow()

    fun add(query: String) {
        val q = query.trim()
        if (q.length < 2) return
        _items.update { list -> (listOf(q) + list.filterNot { it.equals(q, ignoreCase = true) }).take(MAX) }
        save()
    }

    fun remove(query: String) {
        _items.update { list -> list.filterNot { it == query } }
        save()
    }

    fun clear() {
        _items.value = emptyList()
        save()
    }

    private fun save() {
        val snapshot = SearchHistoryData(_items.value)
        app.scope.launch { store.write(snapshot) }
    }

    private companion object {
        const val MAX = 12
    }
}

@Serializable
data class RecentData(val items: List<Manga> = emptyList())

/** Titles whose page the user opened lately, newest first, whether or not they read anything. */
class RecentStore(
    private val store: JsonStore<RecentData>,
    private val app: AppScope,
) {
    private val _items = MutableStateFlow(store.readOrDefault().items)
    val items: StateFlow<List<Manga>> = _items.asStateFlow()

    fun push(manga: Manga) {
        _items.update { list -> (listOf(manga) + list.filterNot { it.id == manga.id }).take(MAX) }
        val snapshot = RecentData(_items.value)
        app.scope.launch { store.write(snapshot) }
    }

    private companion object {
        const val MAX = 20
    }
}

/** Where a kept title is in the reader's own life: reading it now, saving it for later, or done with it. */
@Serializable
enum class Shelf(val label: String) {
    Reading("Reading"),
    Plan("Plan to read"),
    Completed("Completed"),
}

@Serializable
data class ShelfData(
    val shelves: Map<String, Shelf> = emptyMap(),
    /** The reader's own named lists, in the order they made them. */
    val listNames: List<String> = emptyList(),
    val lists: Map<String, Set<String>> = emptyMap(),
)

class ShelfStore(
    private val store: JsonStore<ShelfData>,
    private val app: AppScope,
) {
    private val _data = MutableStateFlow(store.readOrDefault())
    val data: StateFlow<ShelfData> = _data.asStateFlow()

    fun reload() { _data.value = store.readOrDefault() }

    fun setShelf(mangaId: String, shelf: Shelf?) {
        _data.update { d -> d.copy(shelves = if (shelf == null) d.shelves - mangaId else d.shelves + (mangaId to shelf)) }
        save()
    }

    fun createList(name: String) {
        val n = name.trim()
        if (n.isEmpty()) return
        _data.update { d -> if (d.listNames.any { it.equals(n, true) }) d else d.copy(listNames = d.listNames + n) }
        save()
    }

    fun deleteList(name: String) {
        _data.update { d ->
            d.copy(listNames = d.listNames - name, lists = d.lists.mapValues { (_, v) -> v - name }.filterValues { it.isNotEmpty() })
        }
        save()
    }

    fun toggleInList(mangaId: String, name: String) {
        _data.update { d ->
            val now = d.lists[mangaId].orEmpty()
            val next = if (name in now) now - name else now + name
            d.copy(lists = if (next.isEmpty()) d.lists - mangaId else d.lists + (mangaId to next))
        }
        save()
    }

    private fun save() {
        val snapshot = _data.value
        app.scope.launch { store.write(snapshot) }
    }
}
