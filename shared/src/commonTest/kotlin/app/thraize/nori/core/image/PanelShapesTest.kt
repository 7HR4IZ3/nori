package app.thraize.nori.core.image

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PanelShapesTest {
    /** A 400 x 600 page of hatched art (no clean lines anywhere), so only gutters drawn on purpose are clean. */
    private fun page(gutter: (x: Int, y: Int) -> Boolean): GrayImage {
        val w = 400
        val h = 600
        val px = ByteArray(w * h) { i ->
            val x = i % w
            val y = i / w
            (if (gutter(x, y)) 255 else if ((x + y) % 4 == 0) 20 else 150).toByte()
        }
        return GrayImage(w, h, px)
    }

    private fun box(l: Float, t: Float, r: Float, b: Float) = Panel(l, t, r, b)

    @Test
    fun aSlantedGutterCutsBothBoxes() {
        // A white gutter from (0, 260) down to (400, 340): the panel above is taller on the right.
        val img = page { x, y -> kotlin.math.abs(y - (260 + x * 0.2f)) < 6 }
        val top = box(0f, 0f, 1f, 340f / 600)
        val bottom = box(0f, 260f / 600, 1f, 1f)
        val (a, b) = PanelShapes.refine(listOf(top, bottom), img)
        // The upper panel now ends along the slant: higher on the left than on the right.
        val leftBottom = a.outline.filter { it.x < 0.05f }.maxOf { it.y }
        val rightBottom = a.outline.filter { it.x > 0.95f }.maxOf { it.y }
        assertTrue(leftBottom < 0.46f && rightBottom > 0.53f, "upper panel ends $leftBottom on the left, $rightBottom on the right")
        val leftTop = b.outline.filter { it.x < 0.05f }.minOf { it.y }
        val rightTop = b.outline.filter { it.x > 0.95f }.minOf { it.y }
        assertTrue(leftTop < 0.46f && rightTop > 0.53f, "lower panel starts $leftTop on the left, $rightTop on the right")
    }

    @Test
    fun boxesMeetingAtALevelGutterStayBoxes() {
        val img = page { _, y -> y in 296..304 }
        val panels = listOf(box(0f, 0f, 1f, 0.49f), box(0f, 0.51f, 1f, 1f))
        assertEquals(panels, PanelShapes.refine(panels, img))
    }

    @Test
    fun aBlankStretchInsideAPanelIsNotAGutter() {
        // A wide white area inside the lower panel, but no gutter between the two boxes.
        val img = page { x, y -> y in 320..460 && x in 0..399 && (x + y) % 9 != 0 }
        val panels = listOf(box(0f, 0f, 1f, 0.5f), box(0f, 0.5f, 1f, 1f))
        assertEquals(panels, PanelShapes.refine(panels, img))
    }

    @Test
    fun aSpreadIsReadPageByPage() {
        val boxes = listOf(
            PanelDetections.Scored(PanelDetections.Box(0.05f, 0.05f, 0.45f, 0.45f), 0.9f), // left page, top
            PanelDetections.Scored(PanelDetections.Box(0.55f, 0.05f, 0.95f, 0.45f), 0.9f), // right page, top
            PanelDetections.Scored(PanelDetections.Box(0.05f, 0.55f, 0.45f, 0.95f), 0.9f), // left page, bottom
            PanelDetections.Scored(PanelDetections.Box(0.55f, 0.55f, 0.95f, 0.95f), 0.9f), // right page, bottom
        )
        val manga = PanelDetections.finish(boxes, rightToLeft = true, spread = true)
        // Right page top to bottom, then left page.
        assertEquals(listOf(0.55f to 0.05f, 0.55f to 0.55f, 0.05f to 0.05f, 0.05f to 0.55f), manga.map { it.left to it.top })
        val comic = PanelDetections.finish(boxes, rightToLeft = false, spread = true)
        assertEquals(listOf(0.05f to 0.05f, 0.05f to 0.55f, 0.55f to 0.05f, 0.55f to 0.55f), comic.map { it.left to it.top })
    }
}
