package app.thraize.nori.core.ui.components

import app.thraize.nori.core.ui.icons.NoriIcons
import app.thraize.nori.core.ui.LocalDesktop
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerScope
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/*
 * Compose lists follow a finger but ignore a dragging mouse, and an ordinary mouse wheel only scrolls vertically, so a
 * sideways row could not be moved with a plain mouse at all. These are the foundation row and pager with one addition: a
 * mouse can take hold of them and pull. Touch is left to the lists themselves, so phones behave exactly as before.
 */

/**
 * [androidx.compose.foundation.lazy.LazyRow] that can also be dragged with a mouse. On a computer, a row of covers also
 * shows an arrow at each end that has more, while the mouse is over it.
 */
@Composable
fun LazyRow(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    verticalAlignment: Alignment.Vertical = Alignment.Top,
    content: LazyListScope.() -> Unit,
) {
    if (!LocalDesktop.current) return PlainRow(modifier, state, contentPadding, horizontalArrangement, verticalAlignment, content)
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val scope = rememberCoroutineScope()
    fun turn(direction: Int) {
        scope.launch { state.animateScrollBy(direction * state.layoutInfo.viewportSize.width * 0.8f, tween(420)) }
    }
    Box(modifier.hoverable(source)) {
        PlainRow(Modifier, state, contentPadding, horizontalArrangement, verticalAlignment, content)
        // Chips are small enough to drag; the arrows would cover them.
        val enough = with(LocalDensity.current) { MIN_ARROW_ROW.roundToPx() }
        val tall by remember(state, enough) { derivedStateOf { state.layoutInfo.viewportSize.height > enough } }
        RowArrow(hovered && tall && state.canScrollBackward, NoriIcons.ChevronLeft, "Back", Modifier.align(Alignment.CenterStart)) { turn(-1) }
        RowArrow(hovered && tall && state.canScrollForward, NoriIcons.ChevronRight, "More", Modifier.align(Alignment.CenterEnd)) { turn(1) }
    }
}

@Composable
private fun RowArrow(visible: Boolean, icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    AnimatedVisibility(visible, modifier.padding(horizontal = 12.dp), enter = fadeIn(), exit = fadeOut()) {
        RoundIconButton(icon, label, onClick)
    }
}

/** Taller than any strip of chips, shorter than any row of covers. */
private val MIN_ARROW_ROW = 120.dp

@Composable
private fun PlainRow(
    modifier: Modifier,
    state: LazyListState,
    contentPadding: PaddingValues,
    horizontalArrangement: Arrangement.Horizontal,
    verticalAlignment: Alignment.Vertical,
    content: LazyListScope.() -> Unit,
) = androidx.compose.foundation.lazy.LazyRow(
    modifier = modifier.mouseDrag(state, ScrollableDefaults.flingBehavior()),
    state = state,
    contentPadding = contentPadding,
    horizontalArrangement = horizontalArrangement,
    verticalAlignment = verticalAlignment,
    content = content,
)

/** [androidx.compose.foundation.pager.HorizontalPager] that can also be dragged with a mouse. */
@Composable
fun HorizontalPager(
    state: PagerState,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    beyondViewportPageCount: Int = PagerDefaults.BeyondViewportPageCount,
    pageSpacing: Dp = 0.dp,
    reverseLayout: Boolean = false,
    key: ((index: Int) -> Any)? = null,
    pageContent: @Composable PagerScope.(page: Int) -> Unit,
) = androidx.compose.foundation.pager.HorizontalPager(
    state = state,
    modifier = modifier.mouseDrag(state, PagerDefaults.flingBehavior(state), reverseLayout),
    contentPadding = contentPadding,
    beyondViewportPageCount = beyondViewportPageCount,
    pageSpacing = pageSpacing,
    reverseLayout = reverseLayout,
    key = key,
    pageContent = pageContent,
)

private fun Modifier.mouseDrag(state: ScrollableState, fling: FlingBehavior, reverseLayout: Boolean = false): Modifier = composed {
    val scope = rememberCoroutineScope()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // Pulling the content one way moves the scroll position the other way.
    val sign = if (ScrollableDefaults.reverseDirection(LayoutDirection.Ltr, Orientation.Horizontal, reverseLayout) != rtl) -1f else 1f
    pointerInput(state, fling, sign) {
        val slop = viewConfiguration.touchSlop
        var glide: Job? = null
        awaitEachGesture {
            // The initial pass: the drag is claimed before the card under the pointer takes it for a click.
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (down.type != PointerType.Mouse) return@awaitEachGesture
            glide?.cancel()
            val tracker = VelocityTracker().apply { addPointerInputChange(down) }
            var moved = 0f
            var movedAcross = 0f
            var dragging = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                    if (dragging) change.consume()
                    break
                }
                tracker.addPointerInputChange(change)
                val step = change.positionChange()
                moved += step.x
                movedAcross += step.y
                if (!dragging) {
                    if (abs(movedAcross) > slop && abs(movedAcross) > abs(moved)) break
                    dragging = abs(moved) > slop
                }
                if (dragging) {
                    state.dispatchRawDelta(step.x * sign)
                    change.consume()
                }
            }
            if (dragging) {
                val velocity = tracker.calculateVelocity().x * sign
                glide = scope.launch { state.scroll { with(fling) { performFling(velocity) } } }
            }
        }
    }
}
