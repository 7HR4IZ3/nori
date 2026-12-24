package app.thraize.nori.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import app.thraize.nori.core.ui.LocalDesktop
import app.thraize.nori.core.ui.theme.Nori
import app.thraize.nori.core.ui.theme.NoriType
import kotlinx.coroutines.delay

enum class TooltipSide { Below, End }

/**
 * Names an icon after the mouse has rested on it for a moment. [source] is the icon's own, so only its hover counts. A
 * finger never hovers, so phones never see one.
 */
@Composable
fun Tooltip(
    text: String,
    source: InteractionSource,
    enabled: Boolean = true,
    side: TooltipSide = TooltipSide.Below,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(modifier) {
        content()
        if (LocalDesktop.current && enabled && text.isNotEmpty()) {
            val hovered by source.collectIsHoveredAsState()
            val pressed by source.collectIsPressedAsState()
            var shown by remember { mutableStateOf(false) }
            // A click has been answered: nothing more to explain until the mouse comes back.
            var clicked by remember { mutableStateOf(false) }
            LaunchedEffect(hovered, pressed) {
                shown = false
                if (!hovered) clicked = false else if (pressed) clicked = true
                if (hovered && !clicked) {
                    delay(REST_MS)
                    shown = true
                }
            }
            if (shown) TooltipBubble(text, side)
        }
    }
}

@Composable
private fun TooltipBubble(text: String, side: TooltipSide) {
    val c = Nori.colors
    val gap = with(LocalDensity.current) { 6.dp.roundToPx() }
    val place = remember(side, gap) {
        object : PopupPositionProvider {
            override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
                fun inside(at: Int, size: Int, room: Int) = at.coerceIn(gap, (room - size - gap).coerceAtLeast(gap))
                if (side == TooltipSide.End) {
                    return IntOffset(anchorBounds.right + gap, inside(anchorBounds.center.y - popupContentSize.height / 2, popupContentSize.height, windowSize.height))
                }
                val below = anchorBounds.bottom + gap
                val fits = below + popupContentSize.height <= windowSize.height
                return IntOffset(
                    inside(anchorBounds.center.x - popupContentSize.width / 2, popupContentSize.width, windowSize.width),
                    if (fits) below else anchorBounds.top - gap - popupContentSize.height,
                )
            }
        }
    }
    val shape = RoundedCornerShape(8.dp)
    Popup(popupPositionProvider = place) {
        Text(
            text,
            style = NoriType.small,
            color = c.ink,
            maxLines = 1,
            modifier = Modifier.clip(shape).background(c.surface).border(1.dp, c.hairline, shape).padding(horizontal = 9.dp, vertical = 5.dp),
        )
    }
}

private const val REST_MS = 450L
