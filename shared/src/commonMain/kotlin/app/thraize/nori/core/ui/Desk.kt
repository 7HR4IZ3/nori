package app.thraize.nori.core.ui

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * What the computer app does differently: more room, a mouse instead of a finger, and no dock along the bottom. A screen
 * asks here instead of deciding for itself, so every page keeps the same margins and card sizes.
 */

/** The sizes a page is laid out with. */
object Desk {
    /** The computer app in a window wide enough for the sidebar. A narrow window keeps the phone's layout. */
    val roomy: Boolean @Composable @ReadOnlyComposable get() = LocalDesktop.current && LocalWide.current

    /** The space between a page's content and its sides. */
    val gutter: Dp @Composable @ReadOnlyComposable get() = if (roomy) 36.dp else 24.dp

    /** Room under a list: phones need enough to scroll clear of the dock. */
    val bottomRoom: Dp @Composable @ReadOnlyComposable get() = if (roomy) 48.dp else 140.dp

    /** The width of a cover in a row that scrolls sideways. */
    val railCard: Dp @Composable @ReadOnlyComposable get() = if (roomy) 158.dp else 128.dp

    val cardGap: Dp @Composable @ReadOnlyComposable get() = if (roomy) 20.dp else 14.dp
    val rowGap: Dp @Composable @ReadOnlyComposable get() = if (roomy) 26.dp else 18.dp

    /** A page of covers. */
    @Composable
    fun covers(): GridCells = GridCells.Adaptive(if (roomy) 156.dp else 104.dp)

    /** A page of cards that are wider than they are tall: one column on a phone, as many as fit on a computer. */
    @Composable
    fun wideCards(): GridCells = if (roomy) GridCells.Adaptive(380.dp) else GridCells.Fixed(1)
}

/** Fills the screen with the window, or puts it back. Null where the system decides that (phones). */
val LocalFullscreen = staticCompositionLocalOf<(() -> Unit)?> { null }

/** Draws a scrollbar. Only the computer app has one to give. */
interface ScrollbarHost {
    @Composable
    fun Vertical(state: ScrollableState, modifier: Modifier)
}

val LocalScrollbar = staticCompositionLocalOf<ScrollbarHost?> { null }

/** A scrollbar along the right edge on a computer, nothing on a phone. */
@Composable
fun BoxScope.PageScrollbar(state: ScrollableState) {
    LocalScrollbar.current?.Vertical(state, Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 4.dp, horizontal = 3.dp))
}

/** Where the mouse was last, in the window. A menu opened by a click appears there. */
class PointerSpot {
    var at: Offset = Offset.Zero
        internal set
}

val LocalPointerSpot = staticCompositionLocalOf { PointerSpot() }

/** Keeps [spot] up to date. Goes on something that fills the window. */
internal fun Modifier.trackPointer(spot: PointerSpot): Modifier = pointerInput(spot) {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull()?.let { spot.at = it.position }
        }
    }
}

/** The mouse's right button. A finger never triggers it. */
fun Modifier.onRightClick(enabled: Boolean = true, action: () -> Unit): Modifier = if (!enabled) this else composed {
    val current by rememberUpdatedState(action)
    pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                // Before the click handler inside sees it: that one takes every button for its own.
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                    event.changes.forEach { it.consume() }
                    current()
                }
            }
        }
    }
}

/** Esc in a search box lets go of it, so that the next key is a shortcut again and not another letter. */
@Composable
fun Modifier.leaveOnEscape(): Modifier {
    val focus = LocalFocusManager.current
    return onPreviewKeyEvent { event ->
        if (event.key != Key.Escape || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        focus.clearFocus()
        true
    }
}
