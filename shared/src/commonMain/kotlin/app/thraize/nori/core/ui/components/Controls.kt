package app.thraize.nori.core.ui.components

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import kotlin.math.roundToInt
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.thraize.nori.core.ui.LocalDesktop
import app.thraize.nori.core.ui.theme.Nori

/** Soft round icon button with a gentle shadow. */
@Composable
fun RoundIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    container: Color = Nori.colors.surface,
    tint: Color = Nori.colors.ink,
) {
    val source = remember { MutableInteractionSource() }
    Tooltip(contentDescription, source, modifier = modifier) {
    Box(
        Modifier
            .size(if (LocalDesktop.current) 40.dp else 44.dp)
            .shadow(6.dp, CircleShape, ambientColor = Color.Transparent, spotColor = Nori.colors.ink.copy(alpha = 0.14f))
            .clip(CircleShape)
            .background(container)
            .border(1.dp, Nori.colors.hairline, CircleShape)
            .clickable(source, LocalIndication.current, role = Role.Button, onClickLabel = contentDescription, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription, tint = tint, modifier = Modifier.size(if (LocalDesktop.current) 20.dp else 22.dp))
    }
    }
}

/** Thin circular progress (0..1) with an optional centered icon. */
@Composable
fun ProgressRing(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = Nori.colors.accent,
    track: Color = Nori.colors.accentSoft,
    strokeWidth: Dp = 3.dp,
    content: @Composable () -> Unit = {},
) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val stroke = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Round)
            val inset = strokeWidth.toPx() / 2
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            drawArc(track, 0f, 360f, false, topLeft = Offset(inset, inset), size = arcSize, style = stroke)
            drawArc(color, -90f, 360f * progress.coerceIn(0f, 1f), false, topLeft = Offset(inset, inset), size = arcSize, style = stroke)
        }
        content()
    }
}

/** Pill switch with a springy thumb. */
@Composable
fun NoriSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Nori.colors
    val thumbX by animateDpAsState(if (checked) 22.dp else 0.dp, spring(dampingRatio = 0.6f))
    val track by animateColorAsState(if (checked) c.accent else c.inkSoft.copy(alpha = 0.25f))
    Box(
        modifier
            .size(width = 52.dp, height = 30.dp)
            .clip(CircleShape)
            .background(track)
            .clickable(role = Role.Switch) { onCheckedChange(!checked) }
            .padding(3.dp),
    ) {
        Box(
            Modifier
                .offset(x = thumbX)
                .size(24.dp)
                .clip(CircleShape)
                .background(Color.White),
        )
    }
}

/**
 * Icon-only segmented control: a compact pill of 2–4 icons, the chosen one lifted on a surface chip.
 * Every option keeps a spoken label even though none is drawn.
 */
@Composable
fun IconSegmented(
    options: List<Pair<ImageVector, String>>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val c = Nori.colors
    androidx.compose.foundation.layout.Row(
        modifier
            .clip(CircleShape)
            .background(c.inkSoft.copy(alpha = 0.10f))
            .border(1.dp, c.hairline, CircleShape)
            .padding(3.dp),
    ) {
        options.forEachIndexed { i, (icon, label) ->
            val on = i == selected
            val bg by animateColorAsState(if (on) c.surface else c.surface.copy(alpha = 0f))
            Box(
                Modifier
                    .size(width = if (compact) 40.dp else 46.dp, height = if (compact) 32.dp else 38.dp)
                    .clip(CircleShape)
                    .background(bg)
                    .clickable(role = Role.RadioButton, onClickLabel = label) { onSelect(i) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, label, tint = if (on) c.accent else c.inkSoft, modifier = Modifier.size(if (compact) 19.dp else 21.dp))
            }
        }
    }
}

/** A thin slider: tap or drag anywhere on the track. [value] and the range are in the caller's own units. */
@Composable
fun NoriSlider(
    value: Float,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    range: ClosedFloatingPointRange<Float> = 0f..1f,
) {
    val c = Nori.colors
    var width by remember { mutableFloatStateOf(1f) }
    val fraction = ((value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
    fun at(x: Float) = onChange(range.start + (x / width).coerceIn(0f, 1f) * (range.endInclusive - range.start))
    val thumb = 22.dp
    Box(
        modifier
            .height(32.dp)
            .onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(range) { detectTapGestures { at(it.x) } }
            .pointerInput(range) { detectDragGestures { change, _ -> change.consume(); at(change.position.x) } },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(c.hairline))
        Box(Modifier.fillMaxWidth(fraction).height(4.dp).clip(CircleShape).background(c.accent))
        Box(
            Modifier
                .offset { IntOffset((fraction * (width - thumb.toPx())).roundToInt(), 0) }
                .size(thumb)
                .shadow(3.dp, CircleShape)
                .clip(CircleShape)
                .background(c.surface)
                .border(1.dp, c.hairline, CircleShape),
        )
    }
}
