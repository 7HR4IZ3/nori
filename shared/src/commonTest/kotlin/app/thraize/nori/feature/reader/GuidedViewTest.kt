package app.thraize.nori.feature.reader

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import app.thraize.nori.core.image.Panel
import kotlinx.coroutines.test.runTest
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GuidedViewTest {
    private val phone = IntSize(1000, 2000)

    private fun near(a: Float, b: Float) = abs(a - b) < 0.5f

    @Test
    fun aPageIsFittedAndCentred() {
        // A manga page (1.5 tall per 1 wide) on a 1:2 screen fills the width.
        val r = pageRectOnSurface(phone, aspect = 1.5f)
        assertEquals(Rect(0f, 250f, 1000f, 1750f), r)
        // A wide page fills the width too; a very tall one fills the height.
        val tall = pageRectOnSurface(phone, aspect = 4f)
        assertTrue(near(tall.width, 500f) && near(tall.height, 2000f) && near(tall.left, 250f))
    }

    @Test
    fun trimGrowsThePageAboutTheCentre() {
        val r = pageRectOnSurface(phone, aspect = 1.5f, trimScale = 1.1f)
        assertTrue(near(r.width, 1100f) && near(r.center.x, 500f) && near(r.center.y, 1000f))
    }

    @Test
    fun aPanelIsFramedInTheMiddle() {
        val page = pageRectOnSurface(phone, aspect = 1.5f)
        // The top-right quarter of the page.
        val box = panelRect(page, Panel(0.5f, 0f, 1f, 0.5f))
        assertEquals(Rect(500f, 250f, 1000f, 1000f), box)
        val (scale, offset) = frameFor(phone, box)
        // 500 wide on a 1000-wide screen, with a little room around it.
        assertTrue(near(scale, 1000f / (500f * 1.08f)), "scale $scale")
        // Its centre lands in the middle of the screen.
        val c = Offset(500f, 1000f)
        val shown = c + (box.center - c) * scale + offset
        assertTrue(near(shown.x, 500f) && near(shown.y, 1000f), "centre at $shown")
    }

    @Test
    fun framingNeverZoomsOutOrPastTheLimit() {
        assertEquals(1f, frameFor(phone, Rect(0f, 0f, 1000f, 2000f)).first)
        assertEquals(ZoomState.MAX, frameFor(phone, Rect(10f, 10f, 20f, 20f)).first)
    }

    @Test
    fun theCameraStaysOnThePage() = runTest {
        val zoom = ZoomState().apply { size = phone }
        zoom.animateTo(2f, Offset(5000f, -5000f), instant = true)
        assertEquals(2f, zoom.scale)
        assertEquals(Offset(500f, -1000f), zoom.offset) // clamped to the page's edge
        zoom.animateTo(1f, Offset(300f, 300f), instant = true)
        assertEquals(Offset.Zero, zoom.offset)
    }
}
