package app.thraize.nori.feature.reader

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.thraize.nori.core.image.Panel
import kotlin.math.min
import kotlin.math.sqrt

/*
 * Panels mode: the camera moves from one panel of the page to the next, zoomed to fit and centred on the screen, with
 * the rest of the page veiled. A page opens on its first panel (on its last when stepping back into it), and the step
 * after its last panel turns the page. Pages where no panels were found are simply shown whole.
 */

/** Where guided reading is on the current page. */
@Stable
class GuidedReading {
    /** The panel in view: -1 is the whole page (while its panels are being found, or when it has none). */
    var panel by mutableIntStateOf(-1)

    /** The current page's panels, in reading order. */
    var panels by mutableStateOf<List<Panel>>(emptyList())

    /** Stepping back onto the previous page: it opens on its last panel instead of its first. */
    var fromEnd = false

    val current: Panel? get() = panels.getOrNull(panel)
}

/** Touches while reading panel by panel: the reading surface hands them here instead of to the page underneath. */
class GuidedInput(
    /** A one-finger swipe; [towardsLeft] is the way the finger moved. */
    val onSwipe: (towardsLeft: Boolean) -> Unit,
    /** A tap at [at], on a surface of [size]. */
    val onTap: (at: Offset, size: IntSize) -> Unit,
)

/** The extra room around a panel when it is framed, so bubbles that spill over its edge stay in view. */
private const val FRAME_PADDING = 1.08f

/**
 * Where the page picture sits on the reading surface: fitted and centred (as a single page is shown), then grown by
 * [trimScale] about the centre ("Trim margins"). [aspect] is the page's height / width.
 */
internal fun pageRectOnSurface(surface: IntSize, aspect: Float, trimScale: Float = 1f): Rect {
    val w = surface.width.toFloat()
    val h = surface.height.toFloat()
    val (iw, ih) = if (aspect > h / w) h / aspect to h else w to w * aspect
    val cx = w / 2f
    val cy = h / 2f
    return Rect(
        cx - iw / 2f * trimScale,
        cy - ih / 2f * trimScale,
        cx + iw / 2f * trimScale,
        cy + ih / 2f * trimScale,
    )
}

/** [panel]'s box on the surface, given where the page sits ([page]). */
internal fun panelRect(page: Rect, panel: Panel): Rect = Rect(
    page.left + panel.left * page.width,
    page.top + panel.top * page.height,
    page.left + panel.right * page.width,
    page.top + panel.bottom * page.height,
)

/** The zoom (scale and pan, as [ZoomState] applies them) that fits [rect] in the middle of a [surface]. */
internal fun frameFor(surface: IntSize, rect: Rect): Pair<Float, Offset> {
    val w = surface.width.toFloat()
    val h = surface.height.toFloat()
    val scale = min(w / (rect.width * FRAME_PADDING), h / (rect.height * FRAME_PADDING)).coerceIn(1f, ZoomState.MAX)
    val offset = Offset(-(rect.center.x - w / 2f) * scale, -(rect.center.y - h / 2f) * scale)
    return scale to offset
}

/**
 * Veils everything but [panel] (drawn in screen terms, following [zoom] as it moves). Fades in when a panel is in
 * view and out when the whole page is.
 */
@Composable
fun PanelSpotlight(zoom: ZoomState, panel: Panel?, page: Rect?, veil: Color, modifier: Modifier = Modifier) {
    val shown by animateFloatAsState(if (panel != null && page != null) 1f else 0f, tween(280))
    // Keep the last outline while fading out, so the veil doesn't vanish at once.
    val last = remember { mutableStateOf<Pair<Panel, Rect>?>(null) }
    if (panel != null && page != null) last.value = panel to page
    Canvas(modifier) {
        val (p, pg) = last.value ?: return@Canvas
        if (shown <= 0.01f) return@Canvas
        val c = Offset(size.width / 2f, size.height / 2f)
        val points = p.outline.map { pt ->
            val onSurface = Offset(pg.left + pt.x * pg.width, pg.top + pt.y * pg.height)
            c + (onSurface - c) * zoom.scale + zoom.offset
        }
        if (points.size < 3) return@Canvas
        // A little breathing room around the panel's own edge.
        val centre = Offset(points.sumOf { it.x.toDouble() }.toFloat() / points.size, points.sumOf { it.y.toDouble() }.toFloat() / points.size)
        val grow = 6.dp.toPx()
        val path = Path().apply {
            fillType = PathFillType.EvenOdd
            addRect(Rect(Offset.Zero, size))
            points.forEachIndexed { i, pt ->
                val d = pt - centre
                val len = sqrt(d.x * d.x + d.y * d.y).coerceAtLeast(1f)
                val out = pt + d / len * grow
                if (i == 0) moveTo(out.x, out.y) else lineTo(out.x, out.y)
            }
            close()
        }
        drawPath(path, veil.copy(alpha = veil.alpha * shown))
    }
}
