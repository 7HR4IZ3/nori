package app.thraize.nori.core.nav

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.thraize.nori.core.ui.LocalDesktop
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * iOS-style navigation stack.
 *
 * - Opening a screen slides it in from the right over the one beneath, which drifts left and dims.
 * - Going back (back button, Android back, or [Navigator.pop] from anywhere) plays that in reverse.
 * - Swiping from the left edge drags the screen with your finger, showing the previous screen beneath;
 *   let go past a third of the width (or flick) to go back, otherwise it snaps back into place.
 *
 * Every screen in the stack stays composed, so going back returns to exactly where you were.
 *
 * On a computer a screen fades in with a small rise instead: a slide the width of a monitor is slow to watch, and there is
 * no finger for it to follow.
 *
 * @param base what's under the whole stack (the tabs).
 * @param edgeSwipe whether a route accepts the edge swipe (off where the left edge has its own job,
 *   like turning pages in the reader).
 */
@Composable
fun StackHost(
    nav: Navigator,
    edgeSwipe: (Route) -> Boolean,
    base: @Composable () -> Unit,
    screen: @Composable (Route) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val desktop = LocalDesktop.current
    val rise = with(LocalDensity.current) { RISE.toPx() }
    /** How far the top screen is pushed off to the right, in px (0 = fully shown). */
    val offset = remember { Animatable(0f) }
    /** What's rendered: follows [Navigator.stack], but keeps a leaving screen until its exit finishes. */
    var shown by remember { mutableStateOf(nav.stack.toList()) }
    var width by remember { mutableStateOf(0f) }

    // Animate every change to the real stack.
    val target = nav.stack.toList()
    LaunchedEffect(target) {
        val before = shown
        when {
            target.size > before.size -> { // opened a screen: slide it in
                shown = target
                offset.snapTo(width)
                offset.animateTo(0f, if (desktop) tween(FADE_MS) else spring(dampingRatio = 1f, stiffness = 420f))
            }
            target.size < before.size -> { // went back: slide the top out, then drop it
                offset.animateTo(width, if (desktop) tween(FADE_MS) else spring(dampingRatio = 1f, stiffness = 520f))
                shown = target
                offset.snapTo(0f)
            }
            else -> shown = target // swapped in place (next chapter): no slide
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        width = constraints.maxWidth.toFloat()
        val w = width.coerceAtLeast(1f)
        val n = shown.size
        /** 0 when the top screen is fully in place, 1 when it's fully off to the right. */
        val gone = (offset.value / w).coerceIn(0f, 1f)

        // Layer k (0 = the tabs, k = n the top screen).
        @Composable
        fun Layer(k: Int, content: @Composable () -> Unit) {
            val isTop = k == n
            val underTop = k == n - 1
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        when {
                            n == 0 -> Unit
                            desktop -> {
                                if (isTop) {
                                    alpha = 1f - gone
                                    translationY = rise * gone
                                } else if (!underTop || gone == 0f) {
                                    alpha = 0f
                                }
                            }
                            isTop -> translationX = offset.value
                            underTop -> translationX = -w * PARALLAX * (1f - gone)
                            else -> alpha = 0f // fully covered: don't bother drawing
                        }
                    }
                    .then(
                        if (isTop && n > 0 && !desktop) {
                            Modifier.drawBehind {
                                // Soft shadow along the left edge of the sliding screen.
                                val s = 18.dp.toPx()
                                drawRect(
                                    Brush.horizontalGradient(
                                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.16f * (1f - gone))),
                                        startX = -s, endX = 0f,
                                    ),
                                    topLeft = Offset(-s, 0f),
                                    size = Size(s, size.height),
                                )
                            }
                        } else Modifier,
                    ),
            ) {
                content()
                if (underTop && n > 0 && !desktop) {
                    // The screen beneath dims slightly while it's covered.
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = DIM * (1f - gone))))
                }
            }
        }

        Layer(0) { base() }
        shown.forEachIndexed { i, route ->
            key(i, route) {
                Layer(i + 1) {
                    val top = i == n - 1
                    Box(
                        Modifier
                            .fillMaxSize()
                            .then(
                                if (top && !desktop && edgeSwipe(route)) {
                                    Modifier.pointerInput(route) {
                                        val edge = EDGE.toPx()
                                        val slop = viewConfiguration.touchSlop
                                        awaitEachGesture {
                                            // Initial pass: claim an edge drag before the screen's own scrolling sees it.
                                            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                            if (down.position.x > edge) return@awaitEachGesture
                                            val tracker = VelocityTracker()
                                            tracker.addPointerInputChange(down)
                                            var dragging = false
                                            var moved = Offset.Zero
                                            while (true) {
                                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                if (!change.pressed) {
                                                    if (dragging) {
                                                        val v = tracker.calculateVelocity().x
                                                        val goBack = v > FLING || (v > -FLING && offset.value > w * COMMIT)
                                                        if (goBack) nav.pop() // the stack effect finishes the slide
                                                        else scope.launch { offset.animateTo(0f, spring(dampingRatio = 1f, stiffness = 520f)) }
                                                    }
                                                    break
                                                }
                                                tracker.addPointerInputChange(change)
                                                moved += change.positionChange()
                                                if (!dragging) {
                                                    if (moved.x > slop && abs(moved.x) > abs(moved.y)) dragging = true
                                                    else if (abs(moved.y) > slop || moved.x < -slop) break // not a back swipe
                                                }
                                                if (dragging) {
                                                    val x = moved.x.coerceAtLeast(0f)
                                                    scope.launch { offset.snapTo(x) }
                                                    change.consume()
                                                }
                                            }
                                        }
                                    }
                                } else Modifier,
                            ),
                    ) { screen(route) }
                }
            }
        }
    }
}

private val EDGE = 24.dp
private val RISE = 10.dp
private const val FADE_MS = 150
private const val PARALLAX = 0.3f
private const val DIM = 0.12f
private const val COMMIT = 0.35f
private const val FLING = 900f
