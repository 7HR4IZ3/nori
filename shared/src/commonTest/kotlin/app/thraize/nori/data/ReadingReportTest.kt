package app.thraize.nori.data

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReadingReportTest {
    private val today = LocalDate(2026, 12, 9) // a Wednesday

    private fun stats(vararg days: Pair<String, DayReading>, years: Map<String, YearTally> = emptyMap()) =
        StatsData(days = days.toMap(), years = years)

    @Test
    fun theWeekChartIsSevenDaysOldestFirstEndingToday() {
        val s = stats("2026-12-09" to DayReading(pages = 30), "2026-12-07" to DayReading(pages = 12), "2026-11-01" to DayReading(pages = 99))

        val bars = s.bars(StatsRange.Week, today)

        assertEquals(7, bars.size)
        // Thu Fri Sat Sun Mon Tue Wed
        assertEquals(listOf("T", "F", "S", "S", "M", "T", "W"), bars.map { it.label })
        assertEquals(listOf(0, 0, 0, 0, 12, 0, 30), bars.map { it.pages })
    }

    @Test
    fun theMonthChartLabelsEveryFifthDayAndTheYearChartSumsEachMonth() {
        val s = stats("2026-12-05" to DayReading(pages = 10), "2026-12-09" to DayReading(pages = 5), "2026-10-20" to DayReading(pages = 40))

        val month = s.bars(StatsRange.Month, today)
        assertEquals(30, month.size)
        assertEquals("5", month.first { it.pages == 10 }.label)

        val year = s.bars(StatsRange.Year, today)
        assertEquals(12, year.size)
        assertEquals(15, year.last().pages) // December: 10 + 5
        assertEquals("D", year.last().label)
        assertEquals(40, year[year.size - 3].pages) // October
    }

    @Test
    fun theLongestStreakIsTheLongestRunOfConsecutiveDays() {
        val s = stats(
            "2026-12-01" to DayReading(pages = 1), "2026-12-02" to DayReading(pages = 1), "2026-12-03" to DayReading(pages = 1),
            "2026-12-05" to DayReading(pages = 1), "2026-12-06" to DayReading(pages = 1),
            "2026-12-08" to DayReading(pages = 0), // opened but read nothing: breaks nothing and counts for nothing
        )

        assertEquals(3, s.longestStreak())
        assertEquals(0, StatsData().longestStreak())
    }

    @Test
    fun theRecapSumsTheYearAndPicksItsFavourites() {
        val s = stats(
            "2026-03-01" to DayReading(pages = 100, chapters = 4, seconds = 3_600),
            "2026-03-02" to DayReading(pages = 250, chapters = 9, seconds = 7_200),
            "2026-03-04" to DayReading(pages = 20, chapters = 1, seconds = 600),
            "2025-12-30" to DayReading(pages = 999, chapters = 99, seconds = 99_999), // last year: not counted
            years = mapOf(
                "2026" to YearTally(
                    titles = mapOf("a" to TitleReading("Berserk", 9), "b" to TitleReading("Vagabond", 5)),
                    genres = mapOf("Action" to 12, "Romance" to 3),
                    sources = mapOf("MangaDex" to 14),
                ),
            ),
        )

        val r = s.recap(2026)

        assertEquals(370, r.pages)
        assertEquals(14, r.chapters)
        assertEquals(11_400L, r.seconds)
        assertEquals(3, r.activeDays)
        assertEquals(2, r.longestStreak)
        assertEquals("Berserk", r.topTitle?.title)
        assertEquals("Action", r.topGenre)
        assertEquals("MangaDex", r.topSource)
        assertEquals(LocalDate(2026, 3, 2), r.busiestDay)
        assertEquals(250, r.busiestPages)
        assertTrue(!r.isEmpty)
    }

    @Test
    fun aYearWithNothingIsEmptyAndTheShareTextSkipsWhatItDoesNotKnow() {
        val empty = StatsData().recap(2026)
        assertTrue(empty.isEmpty)
        assertNull(empty.topTitle)

        val text = stats("2026-03-01" to DayReading(pages = 1234, chapters = 5, seconds = 4_000)).recap(2026).asText()
        assertEquals(
            "My 2026 in Nori\n• 1,234 pages · 5 chapters · 1h 6m\n• 1 day of reading · longest streak 1 day",
            text,
        )
    }

    @Test
    fun readingTimeIsShownInTheUnitThatFits() {
        assertEquals("under a minute", formatReadingTime(30))
        assertEquals("45m", formatReadingTime(45 * 60L))
        assertEquals("3h 20m", formatReadingTime(3 * 3600L + 20 * 60))
    }
}

class ThousandsTest {
    @Test
    fun numbersAreGroupedByThree() {
        assertEquals("0", thousands(0))
        assertEquals("999", thousands(999))
        assertEquals("1,000", thousands(1_000))
        assertEquals("12,345", thousands(12_345))
        assertEquals("1,234,567", thousands(1_234_567))
        assertEquals("-1,234", thousands(-1_234))
    }
}
