package app.thraize.nori.feature.reader

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReaderLayoutTest {
    @Test
    fun singleShowsOnePagePerSpread() {
        val s = buildSpreads(total = 3, double = false, coverAlone = true)
        assertEquals(listOf(Spread(0, null), Spread(1, null), Spread(2, null)), s)
    }

    @Test
    fun doubleWithCoverAlonePairsFromPageTwo() {
        val s = buildSpreads(total = 6, double = true, coverAlone = true)
        assertEquals(
            listOf(Spread(0, null), Spread(1, 2), Spread(3, 4), Spread(5, null)),
            s,
        )
    }

    @Test
    fun doubleFromFirstPairsFromPageOne() {
        val s = buildSpreads(total = 5, double = true, coverAlone = false)
        assertEquals(listOf(Spread(0, 1), Spread(2, 3), Spread(4, null)), s)
    }

    @Test
    fun findsTheSpreadContainingAPage() {
        val s = buildSpreads(total = 6, double = true, coverAlone = true)
        assertEquals(0, spreadIndexOf(s, 0))
        assertEquals(1, spreadIndexOf(s, 1))
        assertEquals(1, spreadIndexOf(s, 2)) // second page of the (1,2) spread
        assertEquals(3, spreadIndexOf(s, 99)) // past the end: the last spread
    }

    @Test
    fun relayoutKeepsYourPlace() {
        val single = buildSpreads(total = 6, double = false, coverAlone = true)
        val double = buildSpreads(total = 6, double = true, coverAlone = true)
        val page = pageOf(single[4], 6) // reading page 5
        assertEquals(page, 4)
        assertEquals(Spread(3, 4), double[spreadIndexOf(double, page)])
    }

    @Test
    fun lonePagesSitLikeABook() {
        val s = buildSpreads(total = 4, double = true, coverAlone = true) // 0 | 1,2 | 3
        assertEquals(Slots(null, 0), ownSlots(s[0], 0, 4)) // cover on the right
        assertEquals(Slots(1, 2), ownSlots(s[1], 1, 4))
        assertEquals(Slots(3, null), ownSlots(s[2], 2, 4)) // leftover on the left
    }

    @Test
    fun emptyChapterStillHasOneView() {
        assertEquals(listOf(Spread(0, null)), buildSpreads(0, double = true, coverAlone = true))
    }

    @Test
    fun chaptersEndOnTheirLastPageWithNoEndCard() {
        for (double in listOf(false, true)) {
            val s = buildSpreads(total = 7, double = double, coverAlone = true)
            assertTrue(s.none { it.first >= 7 })
            assertEquals(6, s.last().second ?: s.last().first) // the last spread holds the last page
        }
    }

    @Test
    fun widePagesAlwaysGetASpreadOfTheirOwn() {
        // Page 3 is a two-page scan: it must not be paired with page 2 or page 4.
        val s = buildSpreads(total = 6, double = true, coverAlone = true, widePages = setOf(3))
        assertEquals(
            listOf(Spread(0, null), Spread(1, 2), Spread(3, null), Spread(4, 5)),
            s,
        )
    }

    @Test
    fun aWidePageBeforeAPairStaysAloneAndPairingResumesAfterIt() {
        val s = buildSpreads(total = 4, double = true, coverAlone = false, widePages = setOf(0))
        assertEquals(listOf(Spread(0, null), Spread(1, 2), Spread(3, null)), s)
    }

    @Test
    fun aComputerWindowFitsOrdinaryPagesAndScrollsOnlyStrips() {
        val wideWindow = 0.65f
        assertTrue(scrollsInSlot(pageAspect = 1.45f, slotAspect = wideWindow, desktop = false)) // a phone on its side
        assertFalse(scrollsInSlot(pageAspect = 1.45f, slotAspect = wideWindow, desktop = true))
        assertTrue(scrollsInSlot(pageAspect = 6f, slotAspect = wideWindow, desktop = true))
    }

    @Test
    fun aTallNarrowWindowStillFitsWhatAPhoneWould() {
        assertFalse(scrollsInSlot(pageAspect = 3f, slotAspect = 2f, desktop = true))
        assertTrue(scrollsInSlot(pageAspect = 3.5f, slotAspect = 2f, desktop = true))
    }
}
