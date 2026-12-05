package app.thraize.nori.feature.reader

import kotlin.test.Test
import kotlin.test.assertEquals

class SegmentsTest {
    private val ui = ReaderUi(
        pages = List(25) { PageState.Loading },
        // Chapter a has 10 pages, chapter b flowed on after it with 15.
        segments = listOf(Segment("a", 0, 10), Segment("b", 10, 15)),
    )

    @Test
    fun pageNumbersRestartAtEachChapterWhenChaptersFlowTogether() {
        assertEquals(0, ui.localPage(0))
        assertEquals(9, ui.localPage(9))
        assertEquals(0, ui.localPage(10))
        assertEquals(14, ui.localPage(24))
        assertEquals(10, ui.localTotal(3))
        assertEquals(15, ui.localTotal(10))
        assertEquals("b", ui.segmentAt(17)?.chapterId)
    }

    @Test
    fun aSingleChapterCountsItsWholeListEvenBeforeSegmentsAreKnown() {
        val plain = ReaderUi(pages = List(7) { PageState.Loading })
        assertEquals(3, plain.localPage(3))
        assertEquals(7, plain.localTotal(3))
    }
}

class ChapterSpreadsTest {
    @Test
    fun pairingAndTheLoneCoverRestartAtEveryChapterWhenChaptersFlowTogether() {
        // Chapter a has 4 pages (0..3), chapter b has 3 (4..6). Two pages at a time, cover alone.
        val spreads = buildSpreads(7, double = true, coverAlone = true, chapterStarts = listOf(0, 4))

        assertEquals(
            listOf(Spread(0, null), Spread(1, 2), Spread(3, null), Spread(4, null), Spread(5, 6)),
            spreads,
        )
        // The first spread of chapter b is a cover too, not a "last odd page".
        assertEquals(Slots(null, 4), ownSlots(spreads[3], 3, 7, setOf(0, 4)))
        assertEquals(Slots(3, null), ownSlots(spreads[2], 2, 7, setOf(0, 4)))
    }

    @Test
    fun withoutChapterStartsNothingChanges() {
        assertEquals(buildSpreads(5, true, true), buildSpreads(5, true, true, chapterStarts = listOf(0)))
    }
}
