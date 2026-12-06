package app.thraize.nori.core.image

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Gives the detector's panels their real shapes. The model draws upright rectangles, so two panels divided by a
 * slanted gutter come out as boxes that each take a slice of the other's art across that gutter. For every pair of
 * neighbouring boxes (touching, overlapping, or a gutter apart) the gutter between them is looked for around their
 * shared edge: a straight line, level or slanted, that is uniformly paper or uniformly black (a white gutter or a
 * drawn black divider) and crosses or follows that edge. Both boxes are then cut along it. Pairs where no clean
 * gutter shows (a bubble straddling two panels, art bleeding across) keep their boxes.
 */
object PanelShapes {
    private data class Pt(val x: Float, val y: Float)

    /** A line: across (y = at + slope * (x - centre)) or down (x = at + slope * (y - centre)). */
    private data class Line(val across: Boolean, val at: Float, val slope: Float, val centre: Float) {
        fun point(u: Float) = if (across) Pt(u, at + slope * (u - centre)) else Pt(at + slope * (u - centre), u)
        fun side(p: Pt) = if (across) p.y - (at + slope * (p.x - centre)) else p.x - (at + slope * (p.y - centre))
    }

    /** Slopes tried for a gutter (rise over run): manga dividers are often steep. */
    private val SLOPES = (-14..14).map { it * 0.05f }

    /** Share of a gutter line that must be one tone (paper, or black for a drawn divider). */
    private const val UNIFORM = 0.86f

    /** [panels] (fractions of the page) with their outlines cut along the gutters between neighbouring pairs. */
    fun refine(panels: List<Panel>, page: GrayImage): List<Panel> {
        if (panels.size < 2) return panels
        val w = page.width.toFloat()
        val h = page.height.toFloat()
        val shapes = panels.map { p -> p.outline.map { Pt(it.x * w, it.y * h) }.toMutableList() }
        for (i in panels.indices) for (j in i + 1 until panels.size) {
            val line = gutterBetween(panels[i], panels[j], page) ?: continue
            shapes[i].replaceWith(clip(shapes[i], line, keepSideOf = Pt(panels[i].centerX * w, panels[i].centerY * h)))
            shapes[j].replaceWith(clip(shapes[j], line, keepSideOf = Pt(panels[j].centerX * w, panels[j].centerY * h)))
        }
        return panels.indices.map { k ->
            val outline = shapes[k]
            if (outline.size < 3) return@map panels[k]
            Panel(
                left = outline.minOf { it.x } / w,
                top = outline.minOf { it.y } / h,
                right = outline.maxOf { it.x } / w,
                bottom = outline.maxOf { it.y } / h,
                outline = outline.map { PanelPoint(it.x / w, it.y / h) },
            )
        }
    }

    private fun MutableList<Pt>.replaceWith(points: List<Pt>) {
        if (points.size < 3) return
        clear()
        addAll(points)
    }

    /**
     * The gutter dividing neighbours [p] and [q], or null when they aren't neighbours or no clean gutter shows.
     * One sits above the other (the gutter runs across) or beside it (the gutter runs down). The line must be one
     * tone along the stretch both share, separate their middles, and cross or follow their shared edge: the zone
     * between one's far edge and the other's near edge. Of all such lines, the middle of the widest band of them.
     */
    private fun gutterBetween(p: Panel, q: Panel, page: GrayImage): Line? {
        val w = page.width.toFloat()
        val h = page.height.toFloat()
        val apartDown = abs(p.centerY - q.centerY) / ((p.height + q.height) / 2f)
        val apartAcross = abs(p.centerX - q.centerX) / ((p.width + q.width) / 2f)
        val across = apartDown >= apartAcross
        // In the line's own terms: u runs along it, v across it. "first" is the panel above (or on the left).
        val (first, second) = if (across) {
            if (p.centerY <= q.centerY) p to q else q to p
        } else {
            if (p.centerX <= q.centerX) p to q else q to p
        }
        fun uStart(x: Panel) = if (across) x.left * w else x.top * h
        fun uEnd(x: Panel) = if (across) x.right * w else x.bottom * h
        fun vStart(x: Panel) = if (across) x.top * h else x.left * w
        fun vEnd(x: Panel) = if (across) x.bottom * h else x.right * w
        val uFrom = max(uStart(p), uStart(q))
        val uTo = min(uEnd(p), uEnd(q))
        // Neighbours share a good stretch side by side...
        val shortest = min(uEnd(p) - uStart(p), uEnd(q) - uStart(q))
        if (uTo - uFrom < shortest * 0.3f || uTo - uFrom < 8f) return null
        // ...and sit close: overlapping, touching, or a gutter apart.
        val gap = vStart(second) - vEnd(first)
        val span = if (across) h else w
        if (gap > span * 0.03f) return null
        val slack = max(3f, span * 0.01f)
        val edgeFrom = min(vEnd(first), vStart(second)) - slack
        val edgeTo = max(vEnd(first), vStart(second)) + slack
        // Search reach either side of the shared edge: well into both panels, never past their middles.
        val reach = 0.4f * min(vEnd(first) - vStart(first), vEnd(second) - vStart(second))
        val searchFrom = (edgeFrom - reach).toInt()
        val searchTo = (edgeTo + reach).toInt()
        val centre = (uFrom + uTo) / 2f
        val cFirst = Pt(first.centerX * w, first.centerY * h)
        val cSecond = Pt(second.centerX * w, second.centerY * h)

        // A level (or upright) gutter right between the two boxes: they already meet as they should.
        for (v in edgeFrom.toInt()..edgeTo.toInt()) {
            if (tone(page, Line(across, v.toFloat(), 0f, centre), uFrom, uTo) != Tone.Mixed) return null
        }

        var best: Line? = null
        var bestWidth = 0
        for (slope in SLOPES) {
            if (slope == 0f) continue
            val rise = abs(slope) * (uTo - uFrom) / 2f
            var run = 0
            var runTone = Tone.Mixed
            for (v in searchFrom..searchTo + 1) {
                val line = Line(across, v.toFloat(), slope, centre)
                // Where the line runs across the shared stretch: it must meet the zone of the shared edge, and all of
                // it stay near that edge (a steep line can't reach deep into either panel at its ends).
                val low = v - rise
                val high = v + rise
                val fits = v <= searchTo &&
                    high >= edgeFrom && low <= edgeTo &&
                    low >= edgeFrom - reach && high <= edgeTo + reach &&
                    line.side(cFirst) < 0f && line.side(cSecond) > 0f
                val t = if (fits) tone(page, line, uFrom, uTo) else Tone.Mixed
                if (t != Tone.Mixed && (run == 0 || t == runTone)) {
                    run++
                    runTone = t
                } else {
                    // A band of clean lines just ended. It is a gutter only if panels start right at both of its edges
                    // (a border, or art clipped straight); more of the same tone beside it means it's a blank stretch
                    // inside a panel (sky, a white shirt), not a gutter.
                    if (run > 0 && run > bestWidth) {
                        val before = Line(across, (v - run - 2).toFloat(), slope, centre)
                        val after = Line(across, (v + 1).toFloat(), slope, centre)
                        if (edged(page, before, uFrom, uTo, runTone) && edged(page, after, uFrom, uTo, runTone)) {
                            bestWidth = run
                            best = Line(across, v - 1 - (run - 1) / 2f, slope, centre)
                        }
                    }
                    run = if (t != Tone.Mixed) 1 else 0
                    runTone = t
                }
            }
        }
        return best
    }

    private enum class Tone { Light, Dark, Mixed }

    /** Paper is near-white (light screentone is art, not gutter); a drawn divider is near-black. */
    private fun isLight(v: Int) = v >= 228
    private fun isDark(v: Int) = v <= 50

    /** Whether the line is (almost) one tone along [uFrom]..[uTo]: paper all the way, or black all the way. */
    private fun tone(page: GrayImage, line: Line, uFrom: Float, uTo: Float): Tone {
        var light = 0
        var dark = 0
        var n = 0
        forEachPixel(page, line, uFrom, uTo) { v ->
            if (isLight(v)) light++ else if (isDark(v)) dark++
            n++
        }
        return when {
            n == 0 -> Tone.Mixed
            light >= n * UNIFORM -> Tone.Light
            dark >= n * UNIFORM -> Tone.Dark
            else -> Tone.Mixed
        }
    }

    /** At least a third of the line is something other than [gutter]'s tone: a panel's edge, not more gutter. */
    private fun edged(page: GrayImage, line: Line, uFrom: Float, uTo: Float, gutter: Tone): Boolean {
        var other = 0
        var n = 0
        forEachPixel(page, line, uFrom, uTo) { v ->
            if (if (gutter == Tone.Light) !isLight(v) else !isDark(v)) other++
            n++
        }
        return n > 0 && other >= n * 0.33f
    }

    private inline fun forEachPixel(page: GrayImage, line: Line, uFrom: Float, uTo: Float, each: (Int) -> Unit) {
        var u = uFrom
        while (u < uTo) {
            val p = line.point(u)
            val x = p.x.toInt()
            val y = p.y.toInt()
            if (x in 0 until page.width && y in 0 until page.height) each(page.at(x, y))
            u += 1f
        }
    }

    /** The part of convex [shape] on the same side of [line] as [keepSideOf]. */
    private fun clip(shape: List<Pt>, line: Line, keepSideOf: Pt): List<Pt> {
        val sign = if (line.side(keepSideOf) >= 0f) 1f else -1f
        fun keep(p: Pt) = line.side(p) * sign >= 0f
        val out = ArrayList<Pt>()
        for (k in shape.indices) {
            val p = shape[k]
            val q = shape[(k + 1) % shape.size]
            val kp = keep(p)
            val kq = keep(q)
            if (kp) out += p
            if (kp != kq) {
                val sp = line.side(p)
                val sq = line.side(q)
                val t = sp / (sp - sq)
                out += Pt(p.x + (q.x - p.x) * t, p.y + (q.y - p.y) * t)
            }
        }
        return out
    }
}
