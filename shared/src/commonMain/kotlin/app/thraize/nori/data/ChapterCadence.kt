package app.thraize.nori.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * How often a story gets new chapters, worked out from the dates of the ones it already has (no requests): the usual
 * gap between releases, and when the next one is likely.
 */
data class Cadence(
    /** The usual number of days between chapters. */
    val everyDays: Int,
    val lastDate: LocalDate,
    val nextDate: LocalDate,
    /** The last chapter is long overdue: the story looks to be on a break. */
    val onBreak: Boolean,
) {
    /** Due now: the expected day is today or yesterday and nothing has come out today yet. */
    fun isDueToday(today: LocalDate): Boolean = !onBreak && lastDate < today && nextDate <= today && nextDate.daysUntil(today) <= 1

    /** "Usually every week · next around Tue 9 Dec", "Usually every 3 days · due today", "On a break". */
    fun describe(today: LocalDate): String {
        val every = when (everyDays) {
            1 -> "day"
            7 -> "week"
            14 -> "2 weeks"
            30, 31 -> "month"
            else -> "$everyDays days"
        }
        val usual = "Usually every $every"
        return when {
            onBreak -> "$usual · on a break"
            nextDate > today -> "$usual · next around ${label(nextDate)}"
            isDueToday(today) -> "$usual · due today"
            else -> "$usual · expected any day"
        }
    }

    private fun label(date: LocalDate): String {
        val day = when (date.dayOfWeek) {
            DayOfWeek.MONDAY -> "Mon"
            DayOfWeek.TUESDAY -> "Tue"
            DayOfWeek.WEDNESDAY -> "Wed"
            DayOfWeek.THURSDAY -> "Thu"
            DayOfWeek.FRIDAY -> "Fri"
            DayOfWeek.SATURDAY -> "Sat"
            DayOfWeek.SUNDAY -> "Sun"
        }
        val month = when (date.month) {
            Month.JANUARY -> "Jan"
            Month.FEBRUARY -> "Feb"
            Month.MARCH -> "Mar"
            Month.APRIL -> "Apr"
            Month.MAY -> "May"
            Month.JUNE -> "Jun"
            Month.JULY -> "Jul"
            Month.AUGUST -> "Aug"
            Month.SEPTEMBER -> "Sep"
            Month.OCTOBER -> "Oct"
            Month.NOVEMBER -> "Nov"
            Month.DECEMBER -> "Dec"
        }
        return "$day ${date.day} $month"
    }
}

/**
 * The cadence of a story from its chapters' publish times (ISO-8601, any order, gaps allowed). It needs at least three
 * different release days to say anything; same-day batch drops count once. Uses the middle gap of the latest ones, so a
 * single late chapter or a surprise double release does not throw it off.
 */
@OptIn(ExperimentalTime::class)
fun cadenceOf(publishedAt: List<String?>, today: LocalDate): Cadence? {
    val days = publishedAt.mapNotNull { parseDay(it) }.distinct().sortedDescending().take(MAX_DAYS)
    if (days.size < 3) return null
    val gaps = days.zipWithNext { newer, older -> older.daysUntil(newer) }.sorted()
    val usual = gaps[gaps.size / 2].coerceAtLeast(1)
    val last = days.first()
    return Cadence(
        everyDays = usual,
        lastDate = last,
        nextDate = last.plus(usual, DateTimeUnit.DAY),
        // Well past due: three missed rounds, and at least three weeks since the last chapter.
        onBreak = last.daysUntil(today) > maxOf(usual * 3, 21),
    )
}

@OptIn(ExperimentalTime::class)
private fun parseDay(iso: String?): LocalDate? {
    val text = iso ?: return null
    return runCatching { Instant.parse(text).toLocalDateTime(TimeZone.UTC).date }.getOrNull()
        ?: runCatching { LocalDate.parse(text.take(10)) }.getOrNull()
}

private const val MAX_DAYS = 8
