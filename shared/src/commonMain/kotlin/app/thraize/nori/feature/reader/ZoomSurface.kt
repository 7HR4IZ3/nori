package app.thraize.nori.feature.reader

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.thraize.nori.data.ReaderMode
import kotlin.math.abs

/** Zoom level and pan for the reading surface, shared by pinch gestures and the on-screen +/- tools. */
@Stable
class ZoomState {
    var scale by mutableFloatStateOf(1f)
        private set
    var offset by mutableStateOf(Offset.Zero)
        private set
    var size by mutableStateOf(IntSize.Zero)

    val isZoomed: Boolean get() = scale > 1.01f

    fun zoomBy(factor: Float, pan: Offset = Offset.Zero) {
        applyScale(scale * factor)
        offset = clamp(offset + pan)
    }

    /** Zooms so that the spot under [at] (from the surface's corner) stays under it. */
    fun zoomAt(factor: Float, at: Offset) {
        val before = scale
        val spot = at - Offset(size.width / 2f, size.height / 2f) - offset
        applyScale(scale * factor)
        if (isZoomed) offset = clamp(at - Offset(size.width / 2f, size.height / 2f) - spot * (scale / before))
    }

    fun panBy(delta: Offset) {
        offset = clamp(offset + delta)
    }

    fun zoomIn() = applyScale(Levels.firstOrNull { it > scale + 0.01f } ?: MAX)

    fun zoomOut() = applyScale(Levels.lastOrNull { it < scale - 0.01f } ?: 1f)

    fun reset() = applyScale(1f)

    private fun applyScale(value: Float) {
        scale = value.coerceIn(1f, MAX)
        if (scale <= 1.01f) {
            scale = 1f
            offset = Offset.Zero
        } else {
            offset = clamp(offset)
        }
    }

    private fun clamp(o: Offset): Offset = clampAt(scale, o)

    private fun clampAt(s: Float, o: Offset): Offset {
        val maxX = size.width * (s - 1f) / 2f
        val maxY = size.height * (s - 1f) / 2f
        return Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
    }

    /**
     * Glides to [targetScale] / [targetOffset] like a camera: the point in the middle of the screen and the share of
     * the page in view move evenly, so the view travels in a straight line instead of swinging out and back in.
     * [keepOnPage] stops the view at the page's edges; without it the target lands exactly where asked (a panel by
     * the edge of the page still ends up in the middle of the screen).
     */
    suspend fun animateTo(targetScale: Float, targetOffset: Offset, instant: Boolean = false, keepOnPage: Boolean = true) {
        val s1 = targetScale.coerceIn(1f, MAX)
        fun place(s: Float, o: Offset) = if (keepOnPage) clampAt(s, o) else o
        val o1 = if (keepOnPage && s1 <= 1.01f) Offset.Zero else place(s1, targetOffset)
        if (instant || size == IntSize.Zero) {
            scale = s1
            offset = o1
            return
        }
        val s0 = scale
        val o0 = offset
        if (abs(s0 - s1) < 0.001f && (o0 - o1).getDistance() < 0.5f) return
        val c = Offset(size.width / 2f, size.height / 2f)
        // The page point under the middle of the screen, before and after.
        val q0 = c - o0 / s0
        val q1 = c - o1 / s1
        animate(0f, 1f, animationSpec = tween(GLIDE_MS, easing = FastOutSlowInEasing)) { t, _ ->
            val s = 1f / (1f / s0 + (1f / s1 - 1f / s0) * t)
            val q = q0 + (q1 - q0) * t
            scale = s
            offset = place(s, (c - q) * s)
        }
        scale = s1
        offset = o1
    }

    companion object {
        const val MAX = 4f
        private const val GLIDE_MS = 460
        private val Levels = listOf(1.5f, 2f, 3f, 4f)
    }
}

/**
 * Wraps the reader so any mode can be zoomed.
 * - Two fingers always pinch/pan.
 * - Once zoomed, one finger pans (this takes the touch before the reader sees it, so a zoomed page
 *   can't be turned by accident). In scroll mode vertical drags still scroll the strip; only sideways
 *   drags pan.
 */
@Composable
fun ZoomSurface(
    zoom: ZoomState,
    mode: ReaderMode,
    modifier: Modifier = Modifier,
    /** Panel by panel: one-finger taps and swipes go here instead of to the page (pinching still zooms). */
    guided: GuidedInput? = null,
    content: @Composable () -> Unit,
) {
    val guidedNow by rememberUpdatedState(guided)
    Box(
        modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { zoom.size = it }
            .pointerInput(mode, guided != null) {
                val slop = viewConfiguration.touchSlop
                val swipeDistance = 48.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    var decided = false
                    var intercept = false
                    var travelled = Offset.Zero
                    var pinched = false
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val fingers = event.changes.count { it.pressed }
                        if (fingers > 1) {
                            zoom.zoomBy(event.calculateZoom(), event.calculatePan())
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                            decided = true
                            intercept = true
                            pinched = true
                        } else if (guidedNow != null) {
                            // Panel by panel: the page underneath never moves or sees the tap; this decides what it was.
                            travelled += event.calculatePan()
                            event.changes.forEach { it.consume() }
                        } else if (zoom.isZoomed) {
                            val pan = event.calculatePan()
                            travelled += pan
                            if (!decided && travelled.getDistance() > slop) {
                                decided = true
                                intercept = !(mode == ReaderMode.Scroll && abs(travelled.y) > abs(travelled.x))
                            }
                            if (intercept) {
                                zoom.panBy(if (mode == ReaderMode.Scroll) Offset(pan.x, 0f) else pan)
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                    val input = guidedNow
                    if (input != null && !pinched) {
                        when {
                            abs(travelled.x) > swipeDistance && abs(travelled.x) > abs(travelled.y) -> input.onSwipe(travelled.x < 0f)
                            travelled.getDistance() < slop -> input.onTap(down.position, size)
                        }
                    }
                }
            },
    ) {
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                scaleX = zoom.scale
                scaleY = zoom.scale
                translationX = zoom.offset.x
                translationY = zoom.offset.y
            },
        ) { content() }
    }
}
