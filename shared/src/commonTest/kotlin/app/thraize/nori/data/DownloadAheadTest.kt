package app.thraize.nori.data

import app.thraize.nori.domain.Chapter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DownloadAheadTest {
    private fun ch(n: Int) = Chapter("c$n", "m", n.toString(), null, null, "en", 10, null, null)

    @Test
    fun itWaitsUntilYouAreHalfwayThroughAndOnlyDoesItOncePerChapter() {
        fun ask(page: Int, queued: Boolean = false) =
            shouldDownloadAhead(count = 3, wifiOnly = false, metered = false, localPage = page, pagesInChapter = 20, alreadyQueued = queued)

        assertFalse(ask(page = 4))
        assertTrue(ask(page = 10))
        assertTrue(ask(page = 19))
        assertFalse(ask(page = 10, queued = true))
    }

    @Test
    fun offMeansOff() {
        assertFalse(shouldDownloadAhead(0, false, false, 19, 20, false))
    }

    @Test
    fun wifiOnlyStaysOffMobileDataButAnythingGoesWhenItIsNotRequired() {
        assertFalse(shouldDownloadAhead(3, wifiOnly = true, metered = true, localPage = 15, pagesInChapter = 20, alreadyQueued = false))
        assertTrue(shouldDownloadAhead(3, wifiOnly = true, metered = false, localPage = 15, pagesInChapter = 20, alreadyQueued = false))
        assertTrue(shouldDownloadAhead(3, wifiOnly = false, metered = true, localPage = 15, pagesInChapter = 20, alreadyQueued = false))
    }

    @Test
    fun theNextChaptersAreTheOnesAfterThisOne() {
        val all = (1..8).map(::ch)

        assertEquals(listOf("c4", "c5", "c6"), chaptersAfter(all, "c3", 3).map { it.id })
        assertEquals(listOf("c8"), chaptersAfter(all, "c7", 5).map { it.id })
        assertEquals(emptyList(), chaptersAfter(all, "c8", 3))
        assertEquals(emptyList(), chaptersAfter(all, "missing", 3))
    }
}
