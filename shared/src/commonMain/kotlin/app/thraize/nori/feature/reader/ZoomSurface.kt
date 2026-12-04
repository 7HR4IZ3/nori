package app.thraize.nori.feature.reader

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
import app.thraize.nori.data.ReaderMode
import kotlin.math.abs

/** Zoom level and pan for the reading surface, shared by pinch gestures and the on-screen +/- tools. */
@Stable
class ZoomState {
    var scale by mutableFloatStateOf(1f)
        private set
    var offset by mutableStateOf(Offset.Zero)
        private set
    var size: IntSize = IntSize.Zero

    val isZoomed: Boolean get() = scale > 1.01f

    fun zoomBy(factor: Float, pan: Offset = Offset.Zero) {
        applyScale(scale * factor)
        offset = clamp(offset + pan)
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

    private fun clamp(o: Offset): Offset {
        val maxX = size.width * (scale - 1f) / 2f
        val maxY = size.height * (scale - 1f) / 2f
        return Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
    }

    private companion object {
        const val MAX = 4f
        val Levels = listOf(1.5f, 2f, 3f, 4f)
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
    content: @Composable () -> Unit,
) {
    Box(
        modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { zoom.size = it }
            .pointerInput(mode) {
                val slop = viewConfiguration.touchSlop
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    var decided = false
                    var intercept = false
                    var travelled = Offset.Zero
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val fingers = event.changes.count { it.pressed }
                        if (fingers > 1) {
                            zoom.zoomBy(event.calculateZoom(), event.calculatePan())
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                            decided = true
                            intercept = true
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
