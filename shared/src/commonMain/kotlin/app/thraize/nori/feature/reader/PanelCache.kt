package app.thraize.nori.feature.reader

import app.thraize.nori.core.image.Crop
import app.thraize.nori.core.image.Panel
import app.thraize.nori.core.image.PanelShapes
import app.thraize.nori.core.image.PanelDetections
import app.thraize.nori.core.image.PanelFinder
import app.thraize.nori.core.image.decodeGray
import app.thraize.nori.core.image.loadModelInput
import app.thraize.nori.core.image.runPanelModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Long side of the grey copy a page is analysed at: enough to see every gutter, quick to scan. */
private const val ANALYSIS_SIDE = 1200

/** Each page is analysed once; the result is kept for the session (a few hundred pages' worth of rectangles). */
object PanelCache {
    private val mutex = Mutex()
    private val found = LinkedHashMap<String, List<Panel>>()
    private val looking = Mutex()

    /**
     * Turning the page cancels whoever asked, but the model cannot be stopped half way. So a look that has started is finished
     * and kept, and one page is looked at at a time: asking again meanwhile waits for that answer instead of running it twice.
     */
    suspend fun panels(path: String, rightToLeft: Boolean, look: (String, Boolean) -> List<Panel> = ::analyse): List<Panel> {
        val key = "$rightToLeft:$path"
        mutex.withLock { found[key] }?.let { return it }
        return looking.withLock {
            mutex.withLock { found[key] } ?: withContext(NonCancellable + Dispatchers.Default) {
                look(path, rightToLeft).also { panels ->
                    mutex.withLock {
                        found[key] = panels
                        if (found.size > 400) found.remove(found.keys.first())
                    }
                }
            }
        }
    }

    private fun analyse(path: String, rightToLeft: Boolean): List<Panel> =
        detect(path, rightToLeft) ?: decodeGray(path, ANALYSIS_SIDE)?.let { PanelFinder.find(it, rightToLeft) }.orEmpty()

    /**
     * The trained detector's panels, or null when it can't run on this device (the gutter finder stands in then).
     * A two-page spread is also looked at one page at a time, where its panels are bigger to the model; all the
     * proposals are merged. Overlapping boxes are then cut along the slanted gutters between them.
     */
    private fun detect(path: String, rightToLeft: Boolean): List<Panel>? {
        val whole = loadModelInput(path) ?: return null
        val raw = runPanelModel(whole) ?: return null
        val boxes = PanelDetections.boxes(raw, whole).toMutableList()
        if (whole.isSpread) {
            for (half in listOf(Crop(0f, 0.5f), Crop(0.5f, 1f))) {
                val input = loadModelInput(path, half) ?: continue
                runPanelModel(input)?.let { boxes += PanelDetections.boxes(it, input) }
            }
        }
        val panels = PanelDetections.finish(boxes, rightToLeft, spread = whole.isSpread)
        return PanelShapes.refine(panels, whole.gray())
    }
}
