package app.thraize.nori.feature.reader

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.snapping.SnapLayoutInfoProvider
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/*
 * Scroll mode with "Seamless" off: every page sits apart with a gap, and a swipe settles the next page in the middle
 * of the screen. These are the pieces that do the settling.
 */

/** The space between two pages when they are not seamless. */
val PageGap = 6.dp

/*
 * A lazy list measures item offsets from the start of its content, i.e. below the top padding, so the middle of the
 * screen sits at (screen height / 2 - top padding) in those terms.
 */
private val LazyListState.screenMid: Float
    get() = layoutInfo.viewportSize.height / 2f - layoutInfo.beforeContentPadding

/** Middle of the screen, whatever padding the list has above or below. */
private object ScreenCenter : SnapPosition {
    override fun position(
        layoutSize: Int,
        itemSize: Int,
        beforeContentPadding: Int,
        afterContentPadding: Int,
        itemIndex: Int,
        itemCount: Int,
    ): Int = layoutSize / 2 - beforeContentPadding - itemSize / 2
}

/** The page under the middle of the screen, or the nearest one while the middle falls in a gap. */
fun LazyListState.focusItem(): LazyListItemInfo? {
    val mid = screenMid
    val items = layoutInfo.visibleItemsInfo
    return items.firstOrNull { mid >= it.offset && mid < it.offset + it.size }
        ?: items.minByOrNull { abs(it.offset + it.size / 2f - mid) }
}

/** The page at height [screenY] (from the top of the list), or the nearest one when that is in a gap or above the first page. */
fun LazyListState.itemAt(screenY: Float): LazyListItemInfo? {
    val y = screenY - layoutInfo.beforeContentPadding
    return layoutInfo.visibleItemsInfo.firstOrNull { y >= it.offset && y < it.offset + it.size }
        ?: layoutInfo.visibleItemsInfo.minByOrNull { minOf(abs(y - it.offset), abs(y - (it.offset + it.size))) }
}

/**
 * A fling that comes to rest with a page in the middle, and moves one page per swipe however hard the flick.
 * A page taller than the screen can't be centred, so those scroll freely instead.
 */
@Composable
fun rememberPageSnapFling(state: LazyListState): FlingBehavior {
    val free = ScrollableDefaults.flingBehavior()
    val provider = remember(state) {
        val base = SnapLayoutInfoProvider(state, ScreenCenter)
        object : SnapLayoutInfoProvider by base {
            // No coasting before the snap: the swipe's direction picks the neighbouring page and that is where it ends.
            override fun calculateApproachOffset(velocity: Float, decayOffset: Float): Float = 0f
        }
    }
    val snap = rememberSnapFlingBehavior(provider)
    return remember(state, free, snap) {
        object : FlingBehavior {
            override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
                val page = state.focusItem()
                val fits = page != null && page.size <= state.layoutInfo.viewportSize.height
                return if (fits) with(snap) { performFling(initialVelocity) } else with(free) { performFling(initialVelocity) }
            }
        }
    }
}

private suspend fun LazyListState.move(delta: Float, animated: Boolean) {
    if (abs(delta) < 1f) return
    if (animated) animateScrollBy(delta, tween(900, easing = FastOutSlowInEasing)) else scrollBy(delta)
}

/** How far the page in the middle is from exactly centred (0 when it is, or when nothing is laid out yet). */
fun LazyListState.centerError(): Float {
    val page = focusItem() ?: return 0f
    if (page.size > layoutInfo.viewportSize.height) return 0f
    return page.offset + page.size / 2f - screenMid
}

/** Nudges the page in the middle to exactly the middle. */
suspend fun LazyListState.centerFocus() = move(centerError(), animated = false)

/**
 * Brings page [index] to the middle of the screen (a page taller than the screen gets its top edge lined up instead).
 * [heightOf] estimates a page that isn't on screen yet, so the trip lands about right before the last pixels are fixed.
 */
suspend fun LazyListState.settleOn(index: Int, animated: Boolean, heightOf: (Int) -> Int) {
    val viewport = layoutInfo.viewportSize.height
    val top = layoutInfo.beforeContentPadding
    val onScreen = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
    if (onScreen != null) {
        val delta = if (onScreen.size > viewport) onScreen.offset.toFloat() else onScreen.offset + onScreen.size / 2f - screenMid
        move(delta, animated)
        return
    }
    val h = heightOf(index)
    val landing = if (h > viewport) 0 else top - (viewport - h) / 2
    if (animated) animateScrollToItem(index, landing) else scrollToItem(index, landing)
    centerFocus()
}
