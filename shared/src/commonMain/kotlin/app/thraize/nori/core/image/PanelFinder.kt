package app.thraize.nori.core.image

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A page shrunk to a grey picture for analysis: [luma] holds one byte (0 black .. 255 white) per pixel, row by row. */
class GrayImage(val width: Int, val height: Int, val luma: ByteArray) {
    init {
        require(luma.size == width * height) { "luma has ${luma.size} bytes for $width x $height" }
    }

    fun at(x: Int, y: Int): Int = luma[y * width + x].toInt() and 0xFF
}

/** A point as fractions of the page's width and height. */
data class PanelPoint(val x: Float, val y: Float)

/**
 * One panel of a page, as fractions of the page's width and height (0..1), so it fits the page at any size.
 * [outline] is the panel's shape (its convex outline, so slanted and odd-shaped panels keep their form); the
 * left/top/right/bottom box is what a camera would frame.
 */
data class Panel(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val outline: List<PanelPoint> = listOf(PanelPoint(left, top), PanelPoint(right, top), PanelPoint(right, bottom), PanelPoint(left, bottom)),
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
}

/**
 * Finds the panels of a comic or manga page, whatever their shape, and puts them in reading order.
 *
 * The page is cut in two along its best gutter, then each part along its own best gutter, and so on: a recursive
 * cut, like a reader's eye splits a page into rows and then panels. Cuts are straight lines at any of a range of
 * angles, so slanted gutters and trapezoid panels work, and since every part of a convex shape cut by a line is
 * convex too, each panel comes out as a closed polygon. Nothing has to be enclosed by an unbroken border, so a
 * bubble or a caption breaking through a border doesn't matter.
 *
 * A line is a gutter when:
 * - it is mostly paper (a bubble or a sound effect may cross it, so a little ink is allowed);
 * - it never crosses a panel border (a long straight line running across it), which rules out the blank strips
 *   inside a panel, between its borders;
 * - both sides of it show ink along most of its length, the straight edges of the panels it separates, which
 *   rules out the empty sky of a borderless panel.
 * Two panels drawn against a single black line, with no gap at all, are cut along that line.
 *
 * The order falls out of the cuts: for a cut across the page the top part comes first, for a cut down it the right
 * part first in manga ([rightToLeft]) or the left part otherwise.
 *
 * An empty list means "no panels worth guiding through" (a splash page, a blank page, a single picture).
 */
object PanelFinder {
    /** How far from the paper colour a pixel must be to count as ink (JPEG noise and faint paper texture are not). */
    private const val INK_DIFF = 32

    /** Below this a pixel is near-black: the ink panel borders are drawn in. */
    private const val DARK = 80

    /** Final panels smaller than this share of the page (or narrower than [MIN_SIDE] of it) are dropped as specks. */
    private const val MIN_AREA = 0.02f
    private const val MIN_SIDE = 0.07f

    /** At most this share of a gutter line may be ink: bubbles and sound effects drawn across it. */
    private const val MAX_GUTTER_INK = 0.15f

    /** Slopes tried for a cut (rise over run), level first: most gutters are. */
    private val SLOPES = floatArrayOf(0f, -0.04f, 0.04f, -0.08f, 0.08f, -0.14f, 0.14f, -0.22f, 0.22f)

    fun find(image: GrayImage, rightToLeft: Boolean): List<Panel> {
        if (image.width < 16 || image.height < 16) return emptyList()
        val panels = Analysis(image, rightToLeft).panels()
        return if (panels.size < 2) emptyList() else panels
    }

    /** The paper colour: the median of a thin frame around the page, where the margins are. */
    internal fun background(image: GrayImage): Int {
        val w = image.width
        val h = image.height
        val band = max(1, min(w, h) / 50)
        val histogram = IntArray(256)
        var n = 0
        for (y in 0 until h) {
            val edgeRow = y < band || y >= h - band
            for (x in 0 until w) {
                if (edgeRow || x < band || x >= w - band) {
                    histogram[image.at(x, y)]++
                    n++
                }
            }
        }
        var seen = 0
        for (v in 0..255) {
            seen += histogram[v]
            if (seen * 2 >= n) return v
        }
        return 255
    }

    /** A point in pixels. */
    private data class Pt(val x: Float, val y: Float)

    /**
     * A straight line. A "horizontal" line runs along x: y = at + slope * (x - centre). A vertical one runs along y:
     * x = at + slope * (y - centre).
     */
    private data class Line(val horizontal: Boolean, val at: Float, val slope: Float, val centre: Float) {
        fun across(u: Float): Float = at + slope * (u - centre)
        fun point(u: Float): Pt = if (horizontal) Pt(u, across(u)) else Pt(across(u), u)

        /** Which side of the line [p] is on: negative before (above / left), positive after. */
        fun side(p: Pt): Float = if (horizontal) p.y - across(p.x) else p.x - across(p.y)
    }

    private class Analysis(image: GrayImage, private val rightToLeft: Boolean) {
        val w = image.width
        val h = image.height
        private val lightPaper: Boolean
        private val ink = BooleanArray(w * h)
        private val dark = BooleanArray(w * h)

        init {
            val bg = background(image)
            lightPaper = bg >= 128
            for (i in 0 until w * h) {
                val v = image.luma[i].toInt() and 0xFF
                ink[i] = abs(v - bg) > INK_DIFF
                dark[i] = lightPaper && v < DARK
            }
        }

        /**
         * Paper that connects to the page's edge without crossing ink: the margins and gutters. Whatever the flood can't
         * reach (ink, and the blank insides of bordered panels and bubbles) is panel material. Ink is thickened a
         * pixel first, so a hairline gap in a border doesn't let the flood into a panel.
         */
        private val outside: BooleanArray = floodOutside()

        private fun floodOutside(): BooleanArray {
            val n = w * h
            val wall = BooleanArray(n)
            for (y in 0 until h) for (x in 0 until w) {
                val i = y * w + x
                wall[i] = ink[i] || (x > 0 && ink[i - 1]) || (x < w - 1 && ink[i + 1]) || (y > 0 && ink[i - w]) || (y < h - 1 && ink[i + w])
            }
            val reached = BooleanArray(n)
            val queue = IntArray(n)
            var head = 0
            var tail = 0
            fun seed(i: Int) {
                if (!wall[i] && !reached[i]) {
                    reached[i] = true
                    queue[tail++] = i
                }
            }
            for (x in 0 until w) { seed(x); seed((h - 1) * w + x) }
            for (y in 0 until h) { seed(y * w); seed(y * w + w - 1) }
            while (head < tail) {
                val i = queue[head++]
                val x = i % w
                if (x > 0) seed(i - 1)
                if (x < w - 1) seed(i + 1)
                if (i >= w) seed(i - w)
                if (i < n - w) seed(i + w)
            }
            return reached
        }

        /** Panel material: not paper connected to the outside. */
        private fun solidAt(x: Int, y: Int) = x !in 0 until w || y !in 0 until h || !outside[y * w + x]

        private fun inkAt(x: Int, y: Int) = x in 0 until w && y in 0 until h && ink[y * w + x]
        private fun darkAt(x: Int, y: Int) = x in 0 until w && y in 0 until h && dark[y * w + x]

        fun panels(): List<Panel> {
            val page = listOf(Pt(0f, 0f), Pt(w.toFloat(), 0f), Pt(w.toFloat(), h.toFloat()), Pt(0f, h.toFloat()))
            val leaves = mutableListOf<List<Pt>>()
            cut(page, depth = 0, out = leaves)
            val minArea = w * h * MIN_AREA
            return leaves.mapNotNull { region -> panelIn(region) }
                .filter { p -> p.width * w >= w * MIN_SIDE && p.height * h >= h * MIN_SIDE && p.width * p.height * w * h >= minArea }
        }

        /** Cuts [region] along its best gutter and recurses, or keeps it as a leaf; leaves come out in reading order. */
        private fun cut(region: List<Pt>, depth: Int, out: MutableList<List<Pt>>) {
            val line = if (depth < 10) bestCut(region) else null
            if (line == null) {
                out += region
                return
            }
            val before = clip(region, line, keepBefore = true)
            val after = clip(region, line, keepBefore = false)
            // Across: top first. Down: right first for manga.
            val first = if (line.horizontal || !rightToLeft) before else after
            val second = if (first === before) after else before
            cut(first, depth + 1, out)
            cut(second, depth + 1, out)
        }

        // region Finding a gutter

        private class Candidate(val line: Line, val width: Int, val inkShare: Float)

        private fun bestCut(region: List<Pt>): Line? {
            val box = bounds(region)
            val candidates = mutableListOf<Candidate>()
            for (horizontal in booleanArrayOf(true, false)) {
                val vFrom = (if (horizontal) box.y0 else box.x0).toInt()
                val vTo = (if (horizontal) box.y1 else box.x1).toInt()
                val uFrom = if (horizontal) box.x0 else box.y0
                val uTo = if (horizontal) box.x1 else box.y1
                val centre = (uFrom + uTo) / 2f
                // Keep cuts off the very edges: a sliver isn't a panel.
                val margin = max(4, ((vTo - vFrom) * 0.06f).toInt())
                for (slope in SLOPES) {
                    // A band of neighbouring clear lines is one gutter; its middle line is the cut.
                    var bandStart = -1
                    var bandInk = 0f
                    for (v in vFrom + margin..vTo - margin) {
                        val line = Line(horizontal, v.toFloat(), slope, centre)
                        val share = if (v < vTo - margin) inkShare(region, line) else 1f
                        if (share <= MAX_GUTTER_INK) {
                            if (bandStart < 0) {
                                bandStart = v
                                bandInk = 0f
                            }
                            bandInk = max(bandInk, share)
                        } else if (bandStart >= 0) {
                            val mid = (bandStart + v - 1) / 2f
                            candidates += Candidate(Line(horizontal, mid, slope, centre), v - bandStart, bandInk)
                            bandStart = -1
                        }
                    }
                }
            }
            // Widest, cleanest gutters first; level ones before slanted at equal merit.
            val ranked = candidates.sortedWith(
                compareByDescending<Candidate> { it.width }.thenBy { it.inkShare }.thenBy { abs(it.line.slope) },
            )
            return ranked.firstOrNull { isGutter(region, it.line) }?.line ?: sharedBorder(region)
        }

        /** The part of [line] inside [region], as a range along it, or null if it misses. */
        private fun span(region: List<Pt>, line: Line): Pair<Float, Float>? {
            // Clip the line against each edge of the convex region (Cyrus-Beck).
            var lo = -1e9f
            var hi = 1e9f
            val area = signedArea(region)
            for (i in region.indices) {
                val a = region[i]
                val b = region[(i + 1) % region.size]
                // Inside is to the left of a->b for a counter-clockwise polygon; flip for clockwise.
                fun inside(p: Pt): Float = ((b.x - a.x) * (p.y - a.y) - (b.y - a.y) * (p.x - a.x)) * (if (area > 0) 1f else -1f)
                val p0 = line.point(0f)
                val p1 = line.point(1f)
                val f0 = inside(p0)
                val f1 = inside(p1)
                val d = f1 - f0
                if (abs(d) < 1e-6f) {
                    if (f0 < 0) return null
                    continue
                }
                val t = -f0 / d
                if (d > 0) lo = max(lo, t) else hi = min(hi, t)
            }
            return if (hi - lo < 2f) null else lo to hi
        }

        /**
         * Share of [line]'s length inside [region] that is panel material (not paper connected to the outside). Stops
         * counting once it is clearly not a gutter.
         */
        private fun inkShare(region: List<Pt>, line: Line): Float {
            val (lo, hi) = span(region, line) ?: return 1f
            val length = hi - lo
            val limit = length * MAX_GUTTER_INK
            var inkCount = 0
            var u = lo
            while (u < hi) {
                val p = line.point(u)
                if (solidAt(p.x.toInt(), p.y.toInt())) {
                    inkCount++
                    if (inkCount > limit) return 1f
                }
                u += 1f
            }
            return inkCount / length
        }

        private fun isGutter(region: List<Pt>, line: Line): Boolean {
            val (lo, hi) = span(region, line) ?: return false
            val length = hi - lo
            // Both parts must be big enough to be panels.
            val before = clip(region, line, keepBefore = true)
            val after = clip(region, line, keepBefore = false)
            val minSide = min(w, h) * MIN_SIDE
            if (thickness(before, line) < minSide || thickness(after, line) < minSide) return false
            if (!crossesNoBorder(line, lo, hi)) return false
            return edgesAlong(line, lo, hi, length)
        }

        /** How far [part] reaches away from [line]. */
        private fun thickness(part: List<Pt>, line: Line): Float = if (part.size < 3) 0f else part.maxOf { abs(line.side(it)) }

        /**
         * A gutter runs between panels, so it never crosses a panel border: a straight line of ink running across it.
         * (A bubble's outline curves away within a few pixels, so bubbles across a gutter are fine.)
         */
        private fun crossesNoBorder(line: Line, lo: Float, hi: Float): Boolean {
            val reach = max(12, (min(w, h) * 0.035f).toInt())
            var u = lo
            while (u < hi) {
                val p = line.point(u)
                val x = p.x.toInt()
                val y = p.y.toInt()
                if (inkAt(x, y) && straightAcross(line, x, y, reach)) return false
                u += 1f
            }
            return true
        }

        /** Ink continues straight through ([x], [y]) for [reach] pixels on both sides of [line], within a pixel. */
        private fun straightAcross(line: Line, x: Int, y: Int, reach: Int): Boolean {
            for (direction in intArrayOf(-1, 1)) {
                for (d in 1..reach) {
                    val ok = if (line.horizontal) {
                        val yy = y + direction * d
                        inkAt(x, yy) || inkAt(x - 1, yy) || inkAt(x + 1, yy)
                    } else {
                        val xx = x + direction * d
                        inkAt(xx, y) || inkAt(xx, y - 1) || inkAt(xx, y + 1)
                    }
                    if (!ok) return false
                }
            }
            return true
        }

        /**
         * Both sides of [line] are panel edges: straight and parallel to it. The nearest ink on each side sits at the same
         * distance along most of the line (a border, or art clipped straight), not at scattered distances (figures,
         * sky). Bubbles drawn across the gutter are the allowed exceptions.
         */
        private fun edgesAlong(line: Line, lo: Float, hi: Float, length: Float): Boolean {
            val reach = max(8, (min(w, h) * 0.05f).toInt())
            val before = IntArray(reach + 1)
            val after = IntArray(reach + 1)
            var samples = 0
            var u = lo
            while (u < hi) {
                samples++
                val p = line.point(u)
                for ((direction, counts) in arrayOf(-1 to before, 1 to after)) {
                    for (d in 1..reach) {
                        val x = if (line.horizontal) p.x else p.x + direction * d
                        val y = if (line.horizontal) p.y + direction * d else p.y
                        if (inkAt(x.toInt(), y.toInt())) {
                            counts[d]++
                            break
                        }
                    }
                }
                u += 2f
            }
            fun straight(counts: IntArray): Boolean {
                // The most common distance, give or take two pixels.
                var best = 0
                for (m in 1..reach) {
                    var c = 0
                    for (d in max(1, m - 2)..min(reach, m + 2)) c += counts[d]
                    best = max(best, c)
                }
                return best >= samples * 0.5f
            }
            return samples > 0 && straight(before) && straight(after)
        }

        /**
         * Two panels drawn against one thin black line with no gap: a level or upright line that is nearly all black,
         * thin, well inside the region, with the black mostly gone a few pixels to either side.
         */
        private fun sharedBorder(region: List<Pt>): Line? {
            if (!lightPaper) return null
            val box = bounds(region)
            val maxThickness = max(3, (max(w, h) * 0.006f).toInt())
            for (horizontal in booleanArrayOf(true, false)) {
                val vFrom = (if (horizontal) box.y0 else box.x0).toInt()
                val vTo = (if (horizontal) box.y1 else box.x1).toInt()
                val centre = if (horizontal) (box.x0 + box.x1) / 2f else (box.y0 + box.y1) / 2f
                fun darkShare(v: Int): Float {
                    val line = Line(horizontal, v + 0.5f, 0f, centre)
                    val (lo, hi) = span(region, line) ?: return 0f
                    var d = 0
                    var n = 0
                    var u = lo
                    while (u < hi) {
                        val p = line.point(u)
                        if (darkAt(p.x.toInt(), p.y.toInt())) d++
                        n++
                        u += 1f
                    }
                    return if (n == 0) 0f else d.toFloat() / n
                }
                val margin = ((vTo - vFrom) * 0.15f).toInt()
                var v = vFrom + margin
                while (v < vTo - margin) {
                    if (darkShare(v) < 0.9f) {
                        v++
                        continue
                    }
                    val runStart = v
                    while (v < vTo - margin && darkShare(v) >= 0.9f) v++
                    if (v - runStart <= maxThickness && darkShare(runStart - maxThickness) < 0.5f && darkShare(v + maxThickness - 1) < 0.5f) {
                        return Line(horizontal, (runStart + v) / 2f, 0f, centre)
                    }
                }
            }
            return null
        }

        // endregion

        // region Geometry

        private class Bounds(val x0: Float, val y0: Float, val x1: Float, val y1: Float)

        private fun bounds(region: List<Pt>) = Bounds(region.minOf { it.x }, region.minOf { it.y }, region.maxOf { it.x }, region.maxOf { it.y })

        private fun signedArea(poly: List<Pt>): Float {
            var s = 0f
            for (i in poly.indices) {
                val a = poly[i]
                val b = poly[(i + 1) % poly.size]
                s += a.x * b.y - b.x * a.y
            }
            return s / 2f
        }

        /** The part of convex [region] on one side of [line] (Sutherland-Hodgman against a single edge). */
        private fun clip(region: List<Pt>, line: Line, keepBefore: Boolean): List<Pt> {
            fun keep(p: Pt) = if (keepBefore) line.side(p) <= 0f else line.side(p) >= 0f
            val out = ArrayList<Pt>()
            for (i in region.indices) {
                val a = region[i]
                val b = region[(i + 1) % region.size]
                val ka = keep(a)
                val kb = keep(b)
                if (ka) out += a
                if (ka != kb) {
                    val sa = line.side(a)
                    val sb = line.side(b)
                    val t = sa / (sa - sb)
                    out += Pt(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
                }
            }
            return out
        }

        /** The ink inside [region], as a panel: its outline hugs the ink (so the margins fall away), or null if empty. */
        private fun panelIn(region: List<Pt>): Panel? {
            val box = bounds(region)
            val x0 = box.x0.toInt().coerceIn(0, w)
            val x1 = kotlin.math.ceil(box.x1).toInt().coerceIn(0, w)
            val y0 = box.y0.toInt().coerceIn(0, h)
            val y1 = kotlin.math.ceil(box.y1).toInt().coerceIn(0, h)
            val points = ArrayList<Pair<Int, Int>>()
            var count = 0
            for (y in y0 until y1) {
                var first = -1
                var last = -1
                for (x in x0 until x1) {
                    if (!ink[y * w + x]) continue
                    if (!insideConvex(region, Pt(x + 0.5f, y + 0.5f))) continue
                    count++
                    if (first < 0) first = x
                    last = x
                }
                if (first >= 0) {
                    points += first to y
                    points += first to y + 1
                    points += last + 1 to y
                    points += last + 1 to y + 1
                }
            }
            if (count < 50) return null
            val hull = simplify(convexHull(points), max(w, h) * 0.006f)
            val left = hull.minOf { it.first }
            val right = hull.maxOf { it.first }
            val top = hull.minOf { it.second }
            val bottom = hull.maxOf { it.second }
            return Panel(
                left.toFloat() / w, top.toFloat() / h, right.toFloat() / w, bottom.toFloat() / h,
                hull.map { (x, y) -> PanelPoint(x.toFloat() / w, y.toFloat() / h) },
            )
        }

        private fun insideConvex(poly: List<Pt>, p: Pt): Boolean {
            var sign = 0
            for (i in poly.indices) {
                val a = poly[i]
                val b = poly[(i + 1) % poly.size]
                val c = (b.x - a.x) * (p.y - a.y) - (b.y - a.y) * (p.x - a.x)
                if (abs(c) < 1e-6f) continue
                val s = if (c > 0) 1 else -1
                if (sign == 0) sign = s else if (s != sign) return false
            }
            return true
        }

        // endregion
    }
}

/** Convex hull (Andrew's monotone chain), counter-clockwise in screen terms. */
internal fun convexHull(points: List<Pair<Int, Int>>): List<Pair<Int, Int>> {
    val sorted = points.distinct().sortedWith(compareBy({ it.first }, { it.second }))
    if (sorted.size < 3) return sorted
    fun cross(o: Pair<Int, Int>, a: Pair<Int, Int>, b: Pair<Int, Int>): Long =
        (a.first - o.first).toLong() * (b.second - o.second) - (a.second - o.second).toLong() * (b.first - o.first)
    val lower = ArrayList<Pair<Int, Int>>()
    for (p in sorted) {
        while (lower.size >= 2 && cross(lower[lower.size - 2], lower[lower.size - 1], p) <= 0) lower.removeAt(lower.size - 1)
        lower += p
    }
    val upper = ArrayList<Pair<Int, Int>>()
    for (p in sorted.asReversed()) {
        while (upper.size >= 2 && cross(upper[upper.size - 2], upper[upper.size - 1], p) <= 0) upper.removeAt(upper.size - 1)
        upper += p
    }
    lower.removeAt(lower.size - 1)
    upper.removeAt(upper.size - 1)
    return lower + upper
}

internal fun polygonArea(poly: List<Pair<Int, Int>>): Float {
    if (poly.size < 3) return 0f
    var s = 0L
    for (i in poly.indices) {
        val (x1, y1) = poly[i]
        val (x2, y2) = poly[(i + 1) % poly.size]
        s += x1.toLong() * y2 - x2.toLong() * y1
    }
    return abs(s) / 2f
}

/** Drops outline corners that sit within [tolerance] of the line through their neighbours (Douglas-Peucker, closed). */
internal fun simplify(poly: List<Pair<Int, Int>>, tolerance: Float): List<Pair<Int, Int>> {
    if (poly.size <= 4) return poly
    fun dp(points: List<Pair<Int, Int>>): List<Pair<Int, Int>> {
        if (points.size < 3) return points
        val (ax, ay) = points.first()
        val (bx, by) = points.last()
        val dx = (bx - ax).toFloat()
        val dy = (by - ay).toFloat()
        val len = kotlin.math.sqrt(dx * dx + dy * dy).coerceAtLeast(1e-3f)
        var far = -1f
        var at = -1
        for (k in 1 until points.size - 1) {
            val (px, py) = points[k]
            val d = abs(dy * (px - ax) - dx * (py - ay)) / len
            if (d > far) {
                far = d
                at = k
            }
        }
        return if (far > tolerance) dp(points.subList(0, at + 1)).dropLast(1) + dp(points.subList(at, points.size)) else listOf(points.first(), points.last())
    }
    // Split the closed outline at its two farthest-apart corners and simplify each half.
    val start = 0
    val opposite = poly.indices.maxByOrNull { val (x, y) = poly[it]; val (sx, sy) = poly[start]; (x - sx) * (x - sx) + (y - sy) * (y - sy) } ?: return poly
    val first = dp(poly.subList(start, opposite + 1))
    val second = dp(poly.subList(opposite, poly.size) + poly.first())
    return (first.dropLast(1) + second.dropLast(1))
}

/**
 * The image file at [path], decoded small (its long side at most [maxSide] pixels) and grey, for [PanelFinder].
 * Blocking: call it off the main thread. Null when the file can't be read or decoded.
 */
expect fun decodeGray(path: String, maxSide: Int): GrayImage?
