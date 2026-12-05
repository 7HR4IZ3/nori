package app.thraize.nori.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus

/** How far back the chart looks. */
enum class StatsRange(val label: String) { Week("Week"), Month("Month"), Year("Year") }

/** One bar of the chart: pages read in a day (or a month, for the year view), with a short label (empty when it would crowd). */
data class Bar(val label: String, val pages: Int)

private val WEEKDAY_LETTERS = listOf("M", "T", "W", "T", "F", "S", "S")
private val MONTH_LETTERS = listOf("J", "F", "M", "A", "M", "J", "J", "A", "S", "O", "N", "D")

/** Pages per day for a week or a month, per month for a year, oldest first, ending today. */
fun StatsData.bars(range: StatsRange, today: LocalDate): List<Bar> = when (range) {
    StatsRange.Week -> (6 downTo 0).map { back ->
        val day = today.minus(back, DateTimeUnit.DAY)
        Bar(WEEKDAY_LETTERS[day.dayOfWeek.ordinal], days[day.toString()]?.pages ?: 0)
    }
    StatsRange.Month -> (29 downTo 0).map { back ->
        val day = today.minus(back, DateTimeUnit.DAY)
        Bar(if (day.day % 5 == 0) day.day.toString() else "", days[day.toString()]?.pages ?: 0)
    }
    StatsRange.Year -> (11 downTo 0).map { back ->
        val month = today.minus(back, DateTimeUnit.MONTH)
        val key = "${month.year}-${twoDigits(month.month.ordinal + 1)}"
        Bar(MONTH_LETTERS[month.month.ordinal], days.filterKeys { it.startsWith(key) }.values.sumOf { it.pages })
    }
}

/** The longest run of days in a row with any reading, ever (within what is kept). */
fun StatsData.longestStreak(): Int {
    val read = days.filterValues { it.pages > 0 }.keys.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.sorted()
    var best = 0
    var run = 0
    var previous: LocalDate? = null
    for (day in read) {
        run = if (previous != null && previous.daysUntil(day) == 1) run + 1 else 1
        best = maxOf(best, run)
        previous = day
    }
    return best
}

/** One year of reading, ready to show and to share. */
data class YearRecap(
    val year: Int,
    val pages: Int,
    val chapters: Int,
    val seconds: Long,
    /** Days with any reading. */
    val activeDays: Int,
    val longestStreak: Int,
    val topTitle: TitleReading?,
    val topGenre: String?,
    val topSource: String?,
    val busiestDay: LocalDate?,
    val busiestPages: Int,
) {
    val isEmpty: Boolean get() = pages == 0 && chapters == 0

    /** A plain-text version for the share sheet. */
    fun asText(): String = buildString {
        appendLine("My $year in Nori")
        appendLine("• ${thousands(pages.toLong())} pages · $chapters chapters · ${formatReadingTime(seconds)}")
        appendLine("• $activeDays ${if (activeDays == 1) "day" else "days"} of reading · longest streak $longestStreak ${if (longestStreak == 1) "day" else "days"}")
        topTitle?.let { appendLine("• Most read: ${it.title} (${it.chapters} ${if (it.chapters == 1) "chapter" else "chapters"})") }
        topGenre?.let { appendLine("• Favourite genre: $it") }
        topSource?.let { appendLine("• Most read on: $it") }
    }.trimEnd()
}

fun StatsData.recap(year: Int): YearRecap {
    val prefix = "$year-"
    val inYear = days.filterKeys { it.startsWith(prefix) }
    val tally = years[year.toString()]
    // Streaks are counted over the year's own days, so a run that began in December counts from January.
    val yearOnly = copy(days = inYear)
    val busiest = inYear.maxByOrNull { it.value.pages }?.takeIf { it.value.pages > 0 }
    return YearRecap(
        year = year,
        pages = inYear.values.sumOf { it.pages },
        chapters = inYear.values.sumOf { it.chapters },
        seconds = inYear.values.sumOf { it.seconds.toLong() },
        activeDays = inYear.values.count { it.pages > 0 },
        longestStreak = yearOnly.longestStreak(),
        topTitle = tally?.titles?.values?.maxByOrNull { it.chapters },
        topGenre = tally?.genres?.maxByOrNull { it.value }?.key,
        topSource = tally?.sources?.maxByOrNull { it.value }?.key,
        busiestDay = busiest?.let { runCatching { LocalDate.parse(it.key) }.getOrNull() },
        busiestPages = busiest?.value?.pages ?: 0,
    )
}

/** "3h 20m", "45m", "under a minute". */
fun formatReadingTime(seconds: Long): String {
    val minutes = seconds / 60
    return when {
        minutes < 1 -> "under a minute"
        minutes < 60 -> "${minutes}m"
        else -> "${minutes / 60}h ${minutes % 60}m"
    }
}

private fun twoDigits(n: Int) = if (n < 10) "0$n" else "$n"

/** 12345 -> "12,345" (common Kotlin has no number formatting of its own). */
fun thousands(n: Long): String {
    val digits = kotlin.math.abs(n).toString()
    val grouped = digits.reversed().chunked(3).joinToString(",").reversed()
    return if (n < 0) "-$grouped" else grouped
}
