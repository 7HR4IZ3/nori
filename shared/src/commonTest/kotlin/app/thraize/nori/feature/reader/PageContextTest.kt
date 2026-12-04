package app.thraize.nori.feature.reader

import app.thraize.nori.data.SettingsData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PageContextTest {
    private fun context(aspects: Map<Int, Float>, autoWide: Boolean = true) = PageContext(
        ui = ReaderUi(settings = SettingsData(autoWidePages = autoWide), pageAspects = aspects),
        onRetry = {}, onNext = {}, onBack = {},
    )

    @Test
    fun aKnownPageKeepsItsOwnShape() {
        assertEquals(1.5f, context(mapOf(0 to 1.5f)).aspectFor(0))
    }

    @Test
    fun anUnmeasuredPageBorrowsTheTypicalOne() {
        // Median of 1.4, 1.42, 1.9 is 1.42: far better than a fixed guess when the real height lands.
        assertEquals(1.42f, context(mapOf(0 to 1.4f, 1 to 1.42f, 2 to 1.9f)).aspectFor(7))
        assertEquals(1.45f, context(emptyMap()).aspectFor(0)) // nothing measured yet: a standard manga page
    }

    @Test
    fun onlyScansWiderThanTallAreWide() {
        val pc = context(mapOf(0 to 1.4f, 1 to 0.7f, 2 to 1.0f))
        assertFalse(pc.isWide(0))
        assertTrue(pc.isWide(1))
        assertFalse(pc.isWide(2)) // square is not a double page
        assertFalse(pc.isWide(9)) // not measured yet
    }

    @Test
    fun theWidePagesSettingTurnsItOff() {
        assertFalse(context(mapOf(1 to 0.7f), autoWide = false).isWide(1))
    }
}
