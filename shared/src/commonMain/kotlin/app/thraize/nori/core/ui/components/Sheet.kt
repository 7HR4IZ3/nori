package app.thraize.nori.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.thraize.nori.core.ui.theme.Nori
import kotlin.math.roundToInt

/**
 * Bottom sheet: grab handle, full width, swipe the handle down (or tap outside) to close.
 *
 * It never grows taller than [maxHeightFraction] of the screen (92% by default) and its [content] scrolls inside
 * that, so it stays usable in landscape where a phone is barely 360dp tall. A [header] stays pinned above the
 * scrolling part and a [footer] (e.g. an Apply button) below it.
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
