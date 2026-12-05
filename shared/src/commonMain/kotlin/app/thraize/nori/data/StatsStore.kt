package app.thraize.nori.data

import app.thraize.nori.core.storage.AppScope
import app.thraize.nori.core.storage.JsonStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/** Pages and finished chapters for one calendar day. */
@Serializable
data class DayReading(val pages: Int = 0, val chapters: Int = 0, val seconds: Int = 0)

/** A story and how many of its chapters were finished (for "most read"). */
@Serializable
data class TitleReading(val title: String, val chapters: Int = 0)

/** One calendar year's tallies of what was read: titles, genres and sources, by chapters finished. */
@Serializable
data class YearTally(
    val titles: Map<String, TitleReading> = emptyMap(),
    val genres: Map<String, Int> = emptyMap(),
    val sources: Map<String, Int> = emptyMap(),
)

@Serializable
data class StatsData(
    /** Keyed by local ISO date (`2026-12-03`). Kept to a rolling window of [StatsStore.KEEP_DAYS]. */
    val days: Map<String, DayReading> = emptyMap(),
    val totalPages: Int = 0,
    val totalChapters: Int = 0,
    /** Time spent reading, counted between page turns (a long pause counts as a short one). */
    val totalSeconds: Long = 0,
    /** Keyed by year (`2026`). Adult-source titles are never named here. */
    val years: Map<String, YearTally> = emptyMap(),
)

/** What the You screen shows, derived from [StatsData] for the last week. */
data class ReadingSummary(
    val pagesThisWeek: Int = 0,
    val chaptersThisWeek: Int = 0,
    val totalPages: Int = 0,
    val totalChapters: Int = 0,
    /** Consecutive days with any reading, ending today (or yesterday if today is still empty). */
    val streak: Int = 0,
)

/**
 * Local-only reading stats: pages turned and chapters finished, bucketed by day so we can show
 * a week and a streak without keeping a history of every page.
 */
class StatsStore(
    private val store: JsonStore<StatsData>,
    private val app: AppScope,
) {
    private val _data = MutableStateFlow(store.readOrDefault())
    val data: StateFlow<StatsData> = _data.asStateFlow()

    fun reload() { _data.value = store.readOrDefault() }

    fun addPage() = record(pages = 1, chapters = 0)

    fun addChapter() = record(pages = 0, chapters = 1)

    /** Reading time since the last page turn. */
    fun addSeconds(seconds: Int) {
        if (seconds <= 0) return
        val day = today().toString()
        _data.update { data ->
            val current = data.days[day] ?: DayReading()
            data.copy(
                days = data.days + (day to current.copy(seconds = current.seconds + seconds)),
                totalSeconds = data.totalSeconds + seconds,
            )
        }
        save()
    }

    /** A chapter was finished for the first time: remember which story, genres and source it belonged to. */
    fun noteChapter(mangaId: String, title: String, source: String, genres: List<String>) {
        val year = today().year.toString()
        _data.update { data ->
            val tally = data.years[year] ?: YearTally()
            val previous = tally.titles[mangaId]
            data.copy(
                years = data.years + (
                    year to tally.copy(
                        titles = tally.titles + (mangaId to TitleReading(title, (previous?.chapters ?: 0) + 1)),
                        genres = genres.fold(tally.genres) { acc, g -> acc + (g to ((acc[g] ?: 0) + 1)) },
                        sources = tally.sources + (source to ((tally.sources[source] ?: 0) + 1)),
                    )
                    ),
            )
        }
        save()
    }

    private fun save() {
        val snapshot = _data.value
        app.scope.launch { store.write(snapshot) }
    }

    private fun record(pages: Int, chapters: Int) {
        val day = today().toString()
        _data.update { data ->
            val current = data.days[day] ?: DayReading()
            // Drop very old days so the file stays tiny forever.
            val days = (data.days + (day to current.copy(pages = current.pages + pages, chapters = current.chapters + chapters)))
                .entries
                .sortedByDescending { it.key }
                .take(KEEP_DAYS)
                .associate { it.key to it.value }
            data.copy(
                days = days,
                totalPages = data.totalPages + pages,
                totalChapters = data.totalChapters + chapters,
            )
        }
        save()
    }

    private companion object {
        /** Enough for this year's recap and last year's. */
        const val KEEP_DAYS = 800
    }
}

/** Local calendar day, used as a stable key for stats. */
@OptIn(ExperimentalTime::class)
fun today(): LocalDate = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date

/** A week's worth of activity plus all-time totals and the current streak. */
@OptIn(ExperimentalTime::class)
fun StatsData.summary(today: LocalDate = today()): ReadingSummary {
    var pages = 0
    var chapters = 0
    for (i in 0 until 7) {
        val day = days[today.minus(i, DateTimeUnit.DAY).toString()] ?: continue
        pages += day.pages
        chapters += day.chapters
    }

    // A streak survives an empty morning: it may end yesterday until today's first page.
    var cursor = if ((days[today.toString()]?.pages ?: 0) > 0) today else today.minus(1, DateTimeUnit.DAY)
    var streak = 0
    while ((days[cursor.toString()]?.pages ?: 0) > 0) {
        streak++
        cursor = cursor.minus(1, DateTimeUnit.DAY)
    }

    return ReadingSummary(
        pagesThisWeek = pages,
        chaptersThisWeek = chapters,
        totalPages = totalPages,
        totalChapters = totalChapters,
        streak = streak,
    )
}
