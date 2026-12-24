package app.thraize.nori.core.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import app.thraize.nori.core.ui.rememberHaptics
import app.thraize.nori.core.ui.theme.Nori
import app.thraize.nori.core.util.ScreenRefresh
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Pull down from the top to reload. A ring fills as you pull; when it is full, letting go reloads, and the ring spins
 * until [refreshing] says the reload is done. Letting go early just puts it back.
 *
 * It only uses the drag the scrolling content could not use, so it never fights the list: the list scrolls normally
 * until it is at the very top, and only then does pulling further fill the ring. A mouse wheel never fills it, because
 * there is nothing to let go of; a keyboard reloads through [ScreenRefresh].
 */
@Composable
fun PullToRefresh(
    refreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    /** How far below the top edge (under the status bar) the ring sits, to clear whatever header the page has. */
    indicatorTop: Dp = 12.dp,
    content: @Composable () -> Unit,
) {
    val c = Nori.colors
    val haptics = rememberHaptics()
    val triggerPx = with(LocalDensity.current) { TRIGGER.toPx() }
    var pull by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var pressed by remember { mutableStateOf(false) }
    val refreshingNow by rememberUpdatedState(refreshing)
    val onRefreshNow by rememberUpdatedState(onRefresh)
    val enabledNow by rememberUpdatedState(enabled)

    DisposableEffect(Unit) {
        val unregister = ScreenRefresh.register {
            if (enabledNow && !busy) {
                busy = true
                onRefreshNow()
            }
        }
        onDispose { unregister() }
    }

    // A reload shows its spinner for at least a moment, and until the screen says it has finished.
    LaunchedEffect(busy) {
        if (busy) {
            delay(MIN_SPIN_MS)
            withTimeoutOrNull(MAX_SPIN_MS) { snapshotFlow { refreshingNow }.first { !it } }
            busy = false
        }
    }

    fun setPull(value: Float) {
        val before = pull
        pull = value.coerceIn(0f, triggerPx * 1.35f)
        dragging = pull > 0f
        if (before < triggerPx && pull >= triggerPx) haptics.tick() // "full": letting go now reloads
    }

    val connection = remember(triggerPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (!enabledNow || busy || source != NestedScrollSource.UserInput || pull <= 0f || available.y >= 0f) return Offset.Zero
                // Pulling back up empties the ring before the list itself moves.
                val take = maxOf(available.y, -pull / RESISTANCE)
                setPull(pull + take * RESISTANCE)
                return Offset(0f, take)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (!enabledNow || busy || source != NestedScrollSource.UserInput || !pressed || available.y <= 0f) return Offset.Zero
                setPull(pull + available.y * RESISTANCE)
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (pull <= 0f) return Velocity.Zero
                val full = pull >= triggerPx
                pull = 0f
                dragging = false
                if (full && !busy) {
                    haptics.soft()
                    busy = true
                    onRefreshNow()
                }
                return available // the release is not a fling
            }
        }
    }

    val progress = if (busy) 1f else (pull / triggerPx).coerceIn(0f, 1f)
    val shown by animateFloatAsState(progress, if (dragging) snap() else spring(stiffness = 500f))

    Box(modifier.trackPress { pressed = it }.nestedScroll(connection)) {
        content()
        if (shown > 0.01f) {
            val slide = with(LocalDensity.current) { 56.dp.toPx() }
            val spin by rememberInfiniteTransition().animateFloat(
                0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
            )
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = indicatorTop)
                    .graphicsLayer {
                        translationY = (shown - 1f) * slide
                        alpha = (shown * 2.5f).coerceAtMost(1f)
                    }
                    .shadow(10.dp, CircleShape, ambientColor = Color.Transparent, spotColor = c.ink.copy(alpha = 0.2f))
                    .clip(CircleShape)
                    .background(c.surface)
                    .border(1.dp, c.hairline, CircleShape)
                    .size(44.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (busy) {
                    ProgressRing(0.28f, Modifier.size(24.dp).graphicsLayer { rotationZ = spin })
                } else {
                    ProgressRing(shown, Modifier.size(24.dp))
                }
            }
        }
    }
}

/** Finger travel (after resistance) that fills the ring. */
private val TRIGGER = 84.dp

/** The finger moves further than the ring fills, so the pull feels weighted. */
private const val RESISTANCE = 0.55f

private const val MIN_SPIN_MS = 700L
private const val MAX_SPIN_MS = 20_000L
