package app.thraize.nori.feature.home

import app.thraize.nori.core.ui.icons.NoriIcons
import kotlin.test.Test
import kotlin.test.assertEquals

class HomeSectionsTest {
    private fun rail(id: String) = RailSection(Rail(id, id, NoriIcons.Flame, emptyList()))
    private val fresh = NewChaptersSection(emptyList())

    @Test
    fun newChaptersComeRightAfterContinueReadingAndBeforeEverythingElse() {
        val sections = listOf(rail("continue"), rail("because:x"), rail("trending"), rail("top"))

        assertEquals(
            listOf("continue", "newchapters", "because:x", "trending", "top"),
            sections.withLeadRows(listOf(fresh)).map { it.id },
        )
    }

    @Test
    fun withNoContinueRowTheyLeadTheList() {
        val sections = listOf(rail("trending"), rail("updated"))

        assertEquals(listOf("newchapters", "trending", "updated"), sections.withLeadRows(listOf(fresh)).map { it.id })
    }

    @Test
    fun recentlyViewedCountsAsAPersonalLeadRowToo() {
        assertEquals(listOf("viewed", "newchapters", "trending"), listOf(rail("viewed"), rail("trending")).withLeadRows(listOf(fresh)).map { it.id })
    }

    @Test
    fun anEmptyHomeJustGetsTheRow() {
        assertEquals(listOf("newchapters"), emptyList<HomeSection>().withLeadRows(listOf(fresh)).map { it.id })
    }
}
