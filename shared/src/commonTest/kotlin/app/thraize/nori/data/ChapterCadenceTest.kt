package app.thraize.nori.data

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChapterCadenceTest {
    private val today = LocalDate(2026, 12, 9) // a Wednesday

    @Test
    fun aWeeklyStoryExpectsItsNextChapterAWeekAfterTheLastOne() {
        val c = cadenceOf(listOf("2026-12-02T10:00:00Z", "2026-11-25T10:00:00Z", "2026-11-18T10:00:00Z", "2026-11-11T09:00:00Z"), today)!!

        assertEquals(7, c.everyDays)
        assertEquals(LocalDate(2026, 12, 2), c.lastDate)
        assertEquals(LocalDate(2026, 12, 9), c.nextDate)
        assertTrue(c.isDueToday(today))
        assertEquals("Usually every week · due today", c.describe(today))
    }

    @Test
    fun aFutureDateIsDescribedByItsDay() {
        val c = cadenceOf(listOf("2026-12-07", "2026-12-04", "2026-12-01", "2026-11-28"), today)!!

        assertEquals(3, c.everyDays)
        assertEquals(LocalDate(2026, 12, 10), c.nextDate)
        assertEquals("Usually every 3 days · next around Thu 10 Dec", c.describe(today))
        assertFalse(c.isDueToday(today))
    }

    @Test
    fun oneLateChapterOrABatchDropDoesNotThrowItOff() {
        // Releases every 7 days, one of them two weeks late, and a same-day double release.
        val c = cadenceOf(
            listOf("2026-12-02T08:00:00Z", "2026-12-02T20:00:00Z", "2026-11-25", "2026-11-18", "2026-11-04", "2026-10-28"),
            today,
        )!!

        assertEquals(7, c.everyDays)
    }

    @Test
    fun aStoryThatWentQuietIsOnABreakAndIsNeverDue() {
        val c = cadenceOf(listOf("2026-09-10", "2026-09-03", "2026-08-27"), today)!!

        assertTrue(c.onBreak)
        assertFalse(c.isDueToday(today))
        assertEquals("Usually every week · on a break", c.describe(today))
    }

    @Test
    fun nothingIsDueOnceTodaysChapterIsOut() {
        val c = cadenceOf(listOf("2026-12-09", "2026-12-02", "2026-11-25"), today)!!

        assertFalse(c.isDueToday(today))
    }

    @Test
    fun tooFewReleasesSaysNothing() {
        assertNull(cadenceOf(listOf("2026-12-02", "2026-11-25"), today))
        assertNull(cadenceOf(listOf("2026-12-02", "2026-12-02", null, "not a date"), today))
        assertNull(cadenceOf(emptyList(), today))
    }
}
