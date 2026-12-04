package app.thraize.nori.feature.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/** The reverse of a page is warm paper whichever theme the app is in: the sheet itself is white. */
private val BackOfPaper = Color(0xFFF3EEE5)

/**
 * Geometry of one fold, in the leaf's own frame (spine on the left).
 *
 * The leaf is a rectangle (the image) bound at [hinge]. It is grabbed at [grab] (a point on its free
 * edge: the top corner, the bottom corner, or anywhere in between) and that point has been carried to
 * [corner]. Real paper folds along the perpendicular bisector of those two points: everything on the grab
 * side of that line flips over it, showing its back. A grab in the middle with no vertical movement gives a
 * straight crease; a corner grab gives a diagonal curl.
 */
internal class FoldGeometry(
    /** The sheet being turned: just the image, wherever it sits on screen. */
    val leaf: Rect,
    /** Where the sheet is bound: the spine in a book, the sheet's own left edge for a single page. */
    val hinge: Float,
    val grab: Offset,
    val corner: Offset,
) {
    private val delta = grab - corner
    private val length = delta.getDistance()

    /** False when the page is lying flat (nothing folded). */
    val active = length > 0.5f
    val mid = (grab + corner) / 2f

    /** Unit vector across the fold line, pointing toward the grabbed (lifted) side. */
    val normal = if (active) delta / length else Offset(1f, 0f)

    /** 0 = flat, 1 = fully turned over onto the other side of the hinge. */
    val progress = ((grab.x - corner.x) / (2f * (grab.x - hinge)).coerceAtLeast(1f)).coerceIn(0f, 1f)

    private val leafPoly = listOf(leaf.topLeft, leaf.topRight, leaf.bottomRight, leaf.bottomLeft)

    /** The part of the page still lying flat. */
    val near: List<Offset> = clip(leafPoly, keepFar = false)

    /** The lifted part, before it's flipped over the fold line. */
    val far: List<Offset> = clip(leafPoly, keepFar = true)

    /** Where the lifted part ends up after folding. */
    val flap: List<Offset> = far.map(::reflect)

    fun reflect(p: Offset): Offset {
        val d = (p.x - mid.x) * normal.x + (p.y - mid.y) * normal.y
        return p - normal * (2f * d)
    }

    /** Reflection across the fold line, for drawing the lifted part where it lands. */
    val matrix: Matrix = Matrix().apply {
        val nx = normal.x
        val ny = normal.y
        val c = 2f * (mid.x * nx + mid.y * ny)
        values[Matrix.ScaleX] = 1f - 2f * nx * nx
        values[Matrix.SkewX] = -2f * nx * ny
        values[Matrix.SkewY] = -2f * nx * ny
        values[Matrix.ScaleY] = 1f - 2f * ny * ny
        values[Matrix.TranslateX] = c * nx
        values[Matrix.TranslateY] = c * ny
    }

    /** One-plane polygon clip (Sutherland–Hodgman) against the fold line. */
    private fun clip(poly: List<Offset>, keepFar: Boolean): List<Offset> {
        if (!active) return if (keepFar) emptyList() else poly
        fun side(p: Offset): Float {
            val s = (p.x - mid.x) * normal.x + (p.y - mid.y) * normal.y
            return if (keepFar) s else -s
        }
        val out = ArrayList<Offset>(poly.size + 2)
        for (i in poly.indices) {
            val a = poly[i]
            val b = poly[(i + 1) % poly.size]
            val sa = side(a)
            val sb = side(b)
            if (sa >= 0f) out += a
            if ((sa >= 0f) != (sb >= 0f)) out += a + (b - a) * (sa / (sa - sb))
        }
        return out
    }
}

private fun pathOf(points: List<Offset>) = Path().apply {
    if (points.isEmpty()) return@apply
    moveTo(points[0].x, points[0].y)
    for (i in 1 until points.size) lineTo(points[i].x, points[i].y)
    close()
}

/**
 * A sheet of paper being turned by hand.
 *
 * [corner] is where the grabbed point of the page's free edge currently is (own frame, px) and [grabY]
 * which point of that edge was grabbed: 0 = the top corner, the page height = the bottom corner, anything
 * in between = the middle of the edge, which turns the whole page with a straight crease. Holding the
 * finger still holds the page at that angle.
 *
 * - [book] = false: the leaf is the whole area and the spine is its left edge. Its back is paper with the
 *   front faintly showing through, like a real sheet. [beneath] is what's revealed.
 * - [book] = true: a two-page spread with the spine in the middle. The leaf is the right half; [other]
 *   stays put, [back] is printed on the leaf's reverse, [beneath] is under the leaf.
 *
 * Everything is composed spine-on-the-left; [mirror] flips the frame for right-to-left reading (page
 * content undoes that flip via [LocalMirrored], so images are never reversed).
 */
@Composable
fun PaperFold(
    corner: Offset,
    grabY: Float,
    /** The sheet being turned (the image's rectangle), own frame px. */
    leaf: Rect,
    /** Where it's bound: the spine in a book, the sheet's left edge for a single page. */
    hinge: Float,
    mirror: Boolean,
    book: Boolean,
    front: @Composable () -> Unit,
    beneath: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    other: @Composable () -> Unit = {},
    back: @Composable () -> Unit = {},
) {
    val density = LocalDensity.current

    BoxWithConstraints(modifier.fillMaxSize().clipToBounds()) {
        val totalW = with(density) { maxWidth.toPx() }
        val half = totalW / 2f
        val halfDp = with(density) { half.toDp() }
        val heightDp = maxHeight // captured: BoxWithConstraintsScope isn't an implicit receiver in nested lambdas
        val leafW = leaf.width

        val g = FoldGeometry(leaf, hinge, Offset(leaf.right, grabY), corner)
        // Shading peaks mid-turn and vanishes at both ends, so settling never "pops".
        val shade = sin(PI * g.progress).toFloat()
        val nearPath = pathOf(g.near)
        val farPath = pathOf(g.far)
        val flapPath = pathOf(g.flap)

        Mirrored(mirror, Modifier.fillMaxSize()) {
            // 1. Underneath: the revealed page (and, in a book, the page that stays put).
            if (book) {
                Row(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f).fillMaxHeight()) { other() }
                    Box(Modifier.weight(1f).fillMaxHeight()) { beneath() }
                }
            } else {
                Box(Modifier.fillMaxSize()) { beneath() }
            }

            if (g.active) {
                // 2. The fold's shadow, falling on the page beneath just past the crease.
                Box(
                    Modifier.fillMaxSize().drawBehind {
                        val band = 48.dp.toPx() * (0.4f + 0.6f * shade)
                        clipPath(farPath) {
                            drawRect(
                                Brush.linearGradient(
                                    listOf(Color.Black.copy(alpha = 0.32f * shade), Color.Transparent),
                                    start = g.mid,
                                    end = g.mid + g.normal * band,
                                ),
                            )
                        }
                    },
                )
            }

            // 3. The part of the page still lying flat.
            Box(
                Modifier.fillMaxSize().drawWithContent {
                    if (!g.active) drawContent() else clipPath(nearPath) { this@drawWithContent.drawContent() }
                },
            ) {
                if (book) {
                    Box(Modifier.offset { IntOffset(half.roundToInt(), 0) }.size(halfDp, heightDp)) { front() }
                } else {
                    Box(Modifier.fillMaxSize()) { front() }
                }
            }

            if (g.active && g.far.isNotEmpty()) {
                // 4. The lifted paper casts a soft shadow onto what it's passing over.
                Box(
                    Modifier.fillMaxSize().drawBehind {
                        val step = 2.5.dp.toPx()
                        for (k in 1..4) {
                            translate(left = -g.normal.x * step * k, top = -g.normal.y * step * k + step * k * 0.5f) {
                                drawPath(flapPath, Color.Black.copy(alpha = 0.055f * shade))
                            }
                        }
                    },
                )

                // 5. The flap: the lifted part, flipped over the fold line, showing the back of the sheet.
                Box(
                    Modifier.fillMaxSize().drawWithContent {
                        withTransform({ transform(g.matrix) }) {
                            clipPath(farPath) {
                                this@drawWithContent.drawContent()
                                // Curvature: darker right at the fold, easing off toward the edge…
                                drawRect(
                                    Brush.linearGradient(
                                        listOf(Color.Black.copy(alpha = 0.30f * shade), Color.Black.copy(alpha = 0.02f * shade)),
                                        start = g.mid,
                                        end = g.mid + g.normal * leafW * 0.9f,
                                    ),
                                )
                                // …with a soft sheen where the paper bends toward the light.
                                drawRect(
                                    Brush.linearGradient(
                                        listOf(Color.White.copy(alpha = 0f), Color.White.copy(alpha = 0.22f * shade), Color.White.copy(alpha = 0f)),
                                        start = g.mid + g.normal * 4.dp.toPx(),
                                        end = g.mid + g.normal * 46.dp.toPx(),
                                    ),
                                )
                            }
                        }
                    },
                ) {
                    // The sheet's reverse is paper, exactly the size of the image; nothing around it moves.
                    Box(
                        Modifier
                            .offset { IntOffset(leaf.left.roundToInt(), leaf.top.roundToInt()) }
                            .size(with(density) { leaf.width.toDp() }, with(density) { leaf.height.toDp() })
                            .background(BackOfPaper),
                    )
                    if (book) {
                        // The page printed on the reverse. Pre-mirrored so it reads upright once turned.
                        Box(
                            Modifier
                                .offset { IntOffset(half.roundToInt(), 0) }
                                .size(halfDp, heightDp)
                                .graphicsLayer { scaleX = -1f },
                        ) { back() }
                    } else {
                        // A single sheet: the front faintly shows through, mirrored by the fold itself.
                        Box(Modifier.fillMaxSize().alpha(0.16f)) { front() }
                    }
                }
            }
        }
    }
}
