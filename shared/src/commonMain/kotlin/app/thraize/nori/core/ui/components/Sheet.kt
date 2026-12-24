package app.thraize.nori.core.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.thraize.nori.core.ui.PlatformBackHandler
import app.thraize.nori.core.ui.LocalDesktop
import app.thraize.nori.core.ui.LocalPointerSpot
import app.thraize.nori.core.ui.PageScrollbar
import app.thraize.nori.core.ui.onRightClick
import app.thraize.nori.core.ui.theme.Nori
import kotlin.math.roundToInt

private enum class SheetStyle { Bottom, Dialog, Menu, Side }

/** Set by [SheetLayer], so a sheet's content never has to know where it is shown. */
private val LocalSheetStyle = staticCompositionLocalOf { SheetStyle.Bottom }

/** True where a [NoriSheet] is a small menu beside the mouse: big pictures and long introductions are left out. */
val sheetIsMenu: Boolean @Composable @ReadOnlyComposable get() = LocalSheetStyle.current == SheetStyle.Menu

/**
 * Shows a [NoriSheet] over the screen while [visible], dimming what is behind it; a tap outside closes it. On a phone it
 * slides up from the bottom. On a computer it appears in the middle of the window, or, when it was opened by a click on
 * something ([atPointer]), as a menu right where the mouse is. One that changes the page behind it ([besidePage]) leaves
 * that page almost undimmed, and on a computer keeps to the right edge.
 */
@Composable
fun SheetLayer(
    visible: Boolean,
    onDismiss: () -> Unit,
    atPointer: Boolean = false,
    besidePage: Boolean = false,
    content: @Composable () -> Unit,
) {
    val style = when {
        !LocalDesktop.current -> SheetStyle.Bottom
        besidePage -> SheetStyle.Side
        atPointer -> SheetStyle.Menu
        else -> SheetStyle.Dialog
    }
    PlatformBackHandler(visible, onDismiss)
    val spot = LocalPointerSpot.current
    // Where it opened: it stays there while the mouse moves on, and while it fades away.
    val at = remember(visible) { if (visible) spot.at else null }
    var place by remember { mutableStateOf(Offset.Zero) }
    if (at != null) place = at
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(if (style == SheetStyle.Menu) Color.Transparent else Color.Black.copy(alpha = if (besidePage) 0.18f else 0.4f))
                    .onRightClick(style != SheetStyle.Bottom, onDismiss)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
            )
        }
        CompositionLocalProvider(LocalSheetStyle provides style) {
            AnimatedVisibility(
                visible,
                when (style) {
                    SheetStyle.Bottom -> Modifier.align(Alignment.BottomCenter)
                    SheetStyle.Dialog -> Modifier.align(Alignment.Center)
                    SheetStyle.Side -> Modifier.align(Alignment.CenterEnd)
                    SheetStyle.Menu -> Modifier.besidePointer { place }
                },
                enter = if (style == SheetStyle.Bottom) slideInVertically { it } + fadeIn() else fadeIn(tween(110)) + scaleIn(tween(110), initialScale = 0.97f),
                exit = if (style == SheetStyle.Bottom) slideOutVertically { it } + fadeOut() else fadeOut(tween(90)),
            ) { content() }
        }
    }
}

/** Places a menu with its corner at [at] (measured from the window's corner), moved in as far as it takes to stay inside. */
private fun Modifier.besidePointer(at: () -> Offset): Modifier = layout { measurable, constraints ->
    val menu = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    layout(constraints.maxWidth, constraints.maxHeight) {
        val edge = 8.dp.roundToPx()
        val corner = at() - (coordinates?.positionInRoot() ?: Offset.Zero)
        menu.place(
            corner.x.roundToInt().coerceIn(edge, (constraints.maxWidth - menu.width - edge).coerceAtLeast(edge)),
            corner.y.roundToInt().coerceIn(edge, (constraints.maxHeight - menu.height - edge).coerceAtLeast(edge)),
        )
    }
}

/**
 * Bottom sheet: grab handle, full width, swipe the handle down (or tap outside) to close.
 *
 * It never grows taller than [maxHeightFraction] of the screen (92% by default) and its [content] scrolls inside
 * that, so it stays usable in landscape where a phone is barely 360dp tall. A [header] stays pinned above the
 * scrolling part and a [footer] (e.g. an Apply button) below it.
 *
 * On a computer the same content sits in a card instead (see [SheetLayer]).
 */
@Composable
fun NoriSheet(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    /** Share of the screen height the sheet may use; the content scrolls inside it. */
    maxHeightFraction: Float = 0.92f,
    /** Pinned above the scrolling part (tabs, a summary), so it stays put while the content moves. */
    header: (@Composable ColumnScope.() -> Unit)? = null,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val style = LocalSheetStyle.current
    if (style != SheetStyle.Bottom) return SheetCard(style, modifier, header, footer, content)
    val c = Nori.colors
    var drag by remember { mutableFloatStateOf(0f) }
    val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier
                .fillMaxWidth()
                // A short sheet still gets room to be useful in landscape, where the screen is barely 360dp tall.
                .heightIn(max = maxOf(maxHeight * maxHeightFraction, minOf(maxHeight * 0.92f, 320.dp)))
                .offset { IntOffset(0, drag.roundToInt()) }
                .shadow(24.dp, shape, ambientColor = Color.Transparent, spotColor = c.ink.copy(alpha = 0.25f))
                .clip(shape)
                .background(c.surface)
                // Swallow taps so they don't fall through to whatever is behind the sheet.
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 18.dp),
        ) {
            // The handle's whole strip is the drag target, so the scrolling content below never fights it.
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(28.dp)
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragEnd = {
                                if (drag > 90.dp.toPx()) onDismiss()
                                drag = 0f
                            },
                            onDragCancel = { drag = 0f },
                        ) { change, dy ->
                            drag = (drag + dy).coerceAtLeast(0f)
                            change.consume()
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(width = 36.dp, height = 4.dp)
                        .clip(CircleShape)
                        .background(c.inkSoft.copy(alpha = 0.3f)),
                )
            }
            header?.invoke(this)
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                content = content,
            )
            footer?.invoke(this)
        }
    }
}

/** What a sheet looks like on a computer: a card of its own, no handle to pull. */
@Composable
private fun SheetCard(
    style: SheetStyle,
    modifier: Modifier,
    header: (@Composable ColumnScope.() -> Unit)?,
    footer: (@Composable ColumnScope.() -> Unit)?,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Nori.colors
    val menu = style == SheetStyle.Menu
    val shape = RoundedCornerShape(if (menu) 16.dp else 24.dp)
    val scroll = rememberScrollState()
    Column(
        modifier
            .padding(if (menu) 0.dp else 24.dp)
            .widthIn(max = if (menu) 344.dp else if (style == SheetStyle.Side) 400.dp else 580.dp)
            .heightIn(max = if (menu) 640.dp else 760.dp)
            .shadow(24.dp, shape, ambientColor = Color.Transparent, spotColor = Color.Black.copy(alpha = 0.45f))
            .clip(shape)
            .background(c.surface)
            .border(1.dp, c.hairline, shape)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .padding(if (menu) 8.dp else 24.dp),
    ) {
        header?.invoke(this)
        Box(Modifier.weight(1f, fill = false)) {
            Column(Modifier.verticalScroll(scroll), content = content)
            if (scroll.maxValue in 1..<Int.MAX_VALUE) Box(Modifier.matchParentSize()) { PageScrollbar(scroll) }
        }
        footer?.invoke(this)
    }
}
