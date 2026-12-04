package app.thraize.nori.feature.reader

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FoldGeometryTest {
    private val w = 400f
    private val h = 600f

    private fun near(a: Offset, b: Offset) = abs(a.x - b.x) < 0.01f && abs(a.y - b.y) < 0.01f

    @Test
    fun flatPageHasNoFold() {
        val g = FoldGeometry(Rect(0f, 0f, w, h), 0f, grab = Offset(w, 300f), corner = Offset(w, 300f))
        assertFalse(g.active)
        assertEquals(4, g.near.size)
        assertTrue(g.far.isEmpty())
        assertEquals(0f, g.progress)
    }

    @Test
    fun edgeGrabMakesAStraightCrease() {
        // Grabbed mid-edge and pulled straight across by 200px: the crease is vertical, halfway.
        val g = FoldGeometry(Rect(0f, 0f, w, h), 0f, grab = Offset(w, 300f), corner = Offset(200f, 300f))
        assertTrue(near(g.normal, Offset(1f, 0f)))
        assertEquals(300f, g.mid.x, 0.01f)
        // The strip x in [300, 400] folds back onto [200, 300].
        assertTrue(g.flap.all { it.x in 199.99f..300.01f })
    }

    @Test
    fun topCornerGrabFoldsDiagonally() {
        val g = FoldGeometry(Rect(0f, 0f, w, h), 0f, grab = Offset(w, 0f), corner = Offset(250f, 120f))
        // The fold is neither vertical nor horizontal…
        assertTrue(abs(g.normal.x) > 0.1f && abs(g.normal.y) > 0.1f)
        // …the grabbed corner lands exactly where the finger carried it…
        assertTrue(near(g.reflect(Offset(w, 0f)), Offset(250f, 120f)))
        // …and only a corner triangle is lifted: the bottom-right corner stays flat.
        assertTrue(g.near.any { near(it, Offset(w, h)) })
    }

    @Test
    fun fullyTurnedPageLiesOnTheOtherSideOfTheSpine() {
        // Book spread: spine at x = 400, leaf [400, 800]; the edge carried all the way to x = 0.
        val g = FoldGeometry(Rect(400f, 0f, 800f, h), 400f, grab = Offset(800f, 300f), corner = Offset(0f, 300f))
        assertEquals(1f, g.progress)
        assertTrue(g.near.isEmpty() || g.near.all { abs(it.x - 400f) < 0.01f }) // nothing left lying on the right
        assertTrue(g.flap.all { it.x in -0.01f..400.01f }) // the whole leaf now covers the left half
    }

    @Test
    fun onlyTheImageTurnsNotItsMargins() {
        // A page image letterboxed inside a taller screen: the sheet is just the image.
        val image = Rect(0f, 100f, w, 500f)
        val g = FoldGeometry(image, 0f, grab = Offset(w, 300f), corner = Offset(100f, 300f))
        assertTrue((g.near + g.far + g.flap).all { it.y in 99.99f..500.01f }) // nothing outside the image moves
    }

    @Test
    fun reflectionMatrixMatchesPointReflection() {
        val g = FoldGeometry(Rect(0f, 0f, w, h), 0f, grab = Offset(w, h), corner = Offset(180f, 420f))
        val p = Offset(350f, 500f)
        val m = g.matrix.map(p)
        assertTrue(near(m, g.reflect(p)))
    }
}
