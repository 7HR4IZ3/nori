package app.thraize.nori.core.image

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Real outputs of both builds of the panel model (TFLite for Android, Core ML for iOS) on four manga pages, recorded
 * with the reference implementation the cleanup was tuned with. The Kotlin cleanup must turn each into the same
 * panels, in the same reading order (right to left).
 */
class PanelDetectionsTest {
    @Serializable
    private class Fixture(
        val page: String,
        val model: String,
        val padX: Float,
        val padY: Float,
        val width: Float,
        val height: Float,
        val raw: List<List<Float>>,
        val expected: List<List<Float>>,
    )

    private val fixtures: List<Fixture> = Json.decodeFromString(
        javaClass.classLoader!!.getResourceAsStream("panel-model-fixtures.json")!!.bufferedReader().readText(),
    )

    @Test
    fun bothModelBuildsGiveTheReferencePanels() {
        assertEquals(8, fixtures.size)
        for (f in fixtures) {
            val input = ModelInput(FloatArray(0), f.padX, f.padY, f.width, f.height)
            val raw = f.raw.map { Detection(it[0], it[1], it[2], it[3], it[4]) }
            val panels = PanelDetections.panels(raw, input, rightToLeft = true)
            assertEquals(f.expected.size, panels.size, "${f.page} (${f.model}): panel count")
            panels.zip(f.expected).forEachIndexed { i, (p, e) ->
                val got = listOf(p.left, p.top, p.right, p.bottom)
                assertTrue(got.zip(e).all { (a, b) -> abs(a - b) < 0.002f }, "${f.page} (${f.model}) panel ${i + 1}: $got vs $e")
            }
        }
    }

    @Test
    fun androidAndIosFindTheSamePanels() {
        for ((page, both) in fixtures.groupBy { it.page }) {
            val (a, b) = both
            assertEquals(a.expected.size, b.expected.size, "$page: both builds find as many panels")
        }
    }

    @Test
    fun aPageCoveredByOneBoxIsNotGuided() {
        val input = ModelInput(FloatArray(0), 0f, 0f, 640f, 640f)
        assertEquals(emptyList(), PanelDetections.panels(listOf(Detection(0.01f, 0.01f, 0.99f, 0.99f, 0.9f)), input, rightToLeft = true))
    }

    @Test
    fun letterboxCentresThePage() {
        val (padX, padY, w, h) = letterbox(1000, 1600).toList()
        assertEquals(400f, w)
        assertEquals(640f, h)
        assertEquals(120f, padX)
        assertEquals(0f, padY)
    }
}
