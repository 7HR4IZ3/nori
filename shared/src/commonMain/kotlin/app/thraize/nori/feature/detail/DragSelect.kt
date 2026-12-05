package app.thraize.nori.feature.detail

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

/**
 * Drag-to-select for a chapter list.
 *
 * A drag-select starts in two ways:
 * - **Long-press** any row, then drag (works from the normal list). With [onLongPress] set, a hold opens that instead
 *   (the chapter menu, which has "Select"), and drag-select then starts from the checkbox column or a hold while selecting.
 * - While selecting, **drag vertically starting in the checkbox column** at the right edge.
 * Rows between where the drag began and where the finger is now are selected (on top of whatever was
 * selected before). Near the top or bottom edge the list scrolls on its own, faster the closer you get.
 * Ordinary scrolling and taps are untouched.
 *
 * This runs in the Initial pass so it can claim a drag before the list's own scrolling does.
 *
 * @param rowIndexForKey maps a LazyColumn item key to a chapter-row index, or -1 for non-chapter items.
 * @param onBegin called once when a drag-select starts on row [Int].
 * @param onRange called whenever the dragged range changes: from the anchor row to the row under the finger.
 */
fun Modifier.dragSelect(
    selecting: Boolean,
    listState: LazyListState,
    scope: CoroutineScope,
    zoneWidth: Dp,
    edge: Dp,
    topEdgeExtra: Dp,
    rowIndexForKey: (Any) -> Int,
    onBegin: (Int) -> Unit,
    onRange: (anchor: Int, current: Int) -> Unit,
    /** Holding a row while not selecting: the row's index. When set, the hold opens that instead of starting a drag-select. */
    onLongPress: ((Int) -> Unit)? = null,
): Modifier = pointerInput(selecting) {
    val slop = viewConfiguration.touchSlop
    val zonePx = zoneWidth.toPx()
    val edgePx = edge.toPx()
    val topPx = edgePx + topEdgeExtra.toPx()

    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)

        fun rowAt(y: Float): Int {
            val item = listState.layoutInfo.visibleItemsInfo.firstOrNull { y >= it.offset && y <= it.offset + it.size }
                ?: return -1
            return rowIndexForKey(item.key)
        }

        val inZone = selecting && down.position.x > size.width - zonePx
        var dragging = false
        var anchor = -1

        if (!inZone) {
            // Hold still for the long-press time; moving or lifting first means a normal scroll or tap.
            val abandoned = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull true
                    if (!change.pressed || (change.position - down.position).getDistance() > slop) return@withTimeoutOrNull true
                }
                @Suppress("UNREACHABLE_CODE")
                false
            }
            if (abandoned != null) return@awaitEachGesture
            anchor = rowAt(down.position.y)
            if (anchor < 0) return@awaitEachGesture
            if (!selecting && onLongPress != null) {
                onLongPress(anchor)
                // Swallow the rest of this touch so letting go doesn't also tap the row.
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    change.consume()
                    if (!change.pressed) break
                }
                return@awaitEachGesture
            }
            dragging = true
            onBegin(anchor)
            onRange(anchor, anchor)
        }

        var pointerY = down.position.y
        var travelled = 0f
        var autoScroll: Job? = null

        // How far to nudge the list this frame, based on how close the finger is to an edge.
        fun autoScrollStep(): Float {
            val height = size.height.toFloat()
            return when {
                pointerY < topPx -> -MAX_STEP * ((topPx - pointerY) / topPx).coerceIn(0f, 1f)
                pointerY > height - edgePx -> MAX_STEP * ((pointerY - (height - edgePx)) / edgePx).coerceIn(0f, 1f)
                else -> 0f
            }
        }

        try {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break
                pointerY = change.position.y

                if (!dragging && inZone) {
                    travelled += change.positionChange().y
                    if (abs(travelled) > slop) {
                        anchor = rowAt(down.position.y)
                        if (anchor < 0) break
                        dragging = true
                        onBegin(anchor)
                    }
                }

                if (dragging) {
                    change.consume() // keep the list from scrolling under the finger
                    val current = rowAt(pointerY)
                    if (current >= 0) onRange(anchor, current)
                    if (autoScroll == null) {
                        autoScroll = scope.launch {
                            while (true) {
                                delay(16)
                                val step = autoScrollStep()
                                if (step != 0f) {
                                    listState.scrollBy(step)
                                    val r = rowAt(pointerY)
                                    if (r >= 0) onRange(anchor, r)
                                }
                            }
                        }
                    }
                }
            }
        } finally {
            autoScroll?.cancel()
        }
    }
}

private const val MAX_STEP = 26f
