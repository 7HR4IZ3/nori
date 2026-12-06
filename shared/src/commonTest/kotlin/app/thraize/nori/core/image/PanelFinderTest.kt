package app.thraize.nori.core.image

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PanelFinderTest {
    /** A drawable test page: [paper] background, panels drawn as bordered boxes with a little "art" inside. */
    private class Page(val w: Int = 600, val h: Int = 900, paper: Int = 250) {
        val px = ByteArray(w * h) { paper.toByte() }

        fun set(x: Int, y: Int, v: Int) {
            if (x in 0 until w && y in 0 until h) px[y * w + x] = v.toByte()
        }

        fun fill(x0: Int, y0: Int, x1: Int, y1: Int, v: Int) {
            for (y in y0 until y1) for (x in x0 until x1) set(x, y, v)
        }

        /** A panel: a 3px border, an empty band (like sky) and some diagonal hatching for art. */
        fun panel(x0: Int, y0: Int, x1: Int, y1: Int, ink: Int = 20, inside: Int = 250) {
            fill(x0, y0, x1, y1, ink)
            fill(x0 + 3, y0 + 3, x1 - 3, y1 - 3, inside)
            val artTop = y0 + (y1 - y0) / 2
            for (y in artTop until y1 - 3) for (x in x0 + 3 until x1 - 3) if ((x + y) % 9 == 0) set(x, y, ink)
        }

        fun image() = GrayImage(w, h, px)
    }

    private fun near(expected: Float, actual: Float) = abs(expected - actual) < 0.02f

    private fun assertPanel(p: Panel, l: Float, t: Float, r: Float, b: Float) {
        assertTrue(near(l, p.left) && near(t, p.top) && near(r, p.right) && near(b, p.bottom), "expected ($l,$t,$r,$b), got $p")
    }

    private fun grid(): Page = Page().apply {
        panel(30, 30, 290, 440)
        panel(310, 30, 570, 440)
        panel(30, 460, 290, 870)
        panel(310, 460, 570, 870)
    }

    @Test
    fun aGridReadsLeftToRight() {
        val panels = PanelFinder.find(grid().image(), rightToLeft = false)
        assertEquals(4, panels.size)
        assertPanel(panels[0], 0.05f, 0.033f, 0.483f, 0.489f)
        assertPanel(panels[1], 0.517f, 0.033f, 0.95f, 0.489f)
        assertPanel(panels[2], 0.05f, 0.511f, 0.483f, 0.967f)
        assertPanel(panels[3], 0.517f, 0.511f, 0.95f, 0.967f)
    }

    @Test
    fun mangaReadsRightToLeft() {
        val panels = PanelFinder.find(grid().image(), rightToLeft = true)
        assertEquals(4, panels.size)
        assertTrue(panels[0].left > 0.5f && panels[0].top < 0.1f) // top right first
        assertTrue(panels[1].left < 0.1f && panels[1].top < 0.1f)
        assertTrue(panels[2].left > 0.5f && panels[2].top > 0.5f)
        assertTrue(panels[3].left < 0.1f && panels[3].top > 0.5f)
    }

    @Test
    fun aTallPanelBesideTwoStackedOnes() {
        val page = Page().apply {
            panel(310, 30, 570, 870) // tall, on the right
            panel(30, 30, 290, 440)
            panel(30, 460, 290, 870)
        }
        val panels = PanelFinder.find(page.image(), rightToLeft = true)
        assertEquals(3, panels.size)
        assertTrue(panels[0].left > 0.5f && panels[0].height > 0.9f) // the tall one first, in manga
        assertTrue(panels[1].left < 0.1f && panels[1].top < 0.1f)
        assertTrue(panels[2].left < 0.1f && panels[2].top > 0.5f)
    }

    @Test
    fun theEmptySkyInsideAPanelIsNotAGutter() {
        val page = Page().apply {
            panel(30, 30, 570, 600) // a wide panel whose top half is empty
            panel(30, 620, 570, 870)
        }
        assertEquals(2, PanelFinder.find(page.image(), rightToLeft = false).size)
    }

    @Test
    fun specksAreNotPanels() {
        val page = grid().apply { fill(295, 885, 305, 895, 0) } // a page number in the bottom margin
        assertEquals(4, PanelFinder.find(page.image(), rightToLeft = false).size)
    }

    @Test
    fun blankAndSplashPagesHaveNoPanels() {
        assertEquals(emptyList(), PanelFinder.find(Page().image(), rightToLeft = false))
        val splash = Page().apply { panel(0, 0, 600, 900) }
        assertEquals(emptyList(), PanelFinder.find(splash.image(), rightToLeft = false))
    }

    @Test
    fun blackPagesWork() {
        val page = Page(paper = 5).apply {
            panel(30, 30, 570, 440, ink = 240, inside = 120)
            panel(30, 460, 570, 870, ink = 240, inside = 120)
        }
        assertEquals(2, PanelFinder.find(page.image(), rightToLeft = false).size)
    }

    @Test
    fun jpegNoiseInTheGuttersIsIgnored() {
        val page = grid().apply {
            for (y in 440 until 460) for (x in 0 until 600) if ((x * 7 + y * 13) % 5 == 0) set(x, y, 225)
        }
        assertEquals(4, PanelFinder.find(page.image(), rightToLeft = false).size)
    }
}
