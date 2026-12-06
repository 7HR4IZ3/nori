package app.thraize.nori.core.image

import kotlin.math.max
import kotlin.math.min

/*
 * Panels found by a small trained detector, which sees panels the gutter-based [PanelFinder] can't (borderless art,
 * bleeds, overlapping figures); see docs/reader.md for the models. Each platform runs its own build with its own
 * runtime (TFLite on Android, Core ML on iOS); the page preparation contract and everything after the raw boxes is here.
 */

/** The model looks at a square of this many pixels (the platform's model decides). */
expect val MODEL_SIZE: Int

/** Below this score the platform's model isn't sure enough that a box is a panel. */
expect val MODEL_MIN_SCORE: Float

/** Grey the page is padded with to make it square, as the model was trained (114 / 255). */
const val MODEL_PAD = 114

/** A vertical slice of a page, as fractions of its width: one half of a two-page spread, or [Whole]. */
data class Crop(val left: Float, val right: Float) {
    val width: Float get() = right - left

    companion object {
        val Whole = Crop(0f, 1f)
    }
}

/**
 * A page (or the [crop] of it) made ready for the model: scaled to fit [MODEL_SIZE] square (keeping its proportions),
 * centred on [MODEL_PAD] grey, as RGB values 0..1, row by row ([MODEL_SIZE] x [MODEL_SIZE] x 3).
 * [contentWidth] x [contentHeight] is the picture's own area within the square, starting at [padX], [padY];
 * [pageWidth] x [pageHeight] is the whole page's size in pixels.
 */
class ModelInput(
    val pixels: FloatArray,
    val padX: Float,
    val padY: Float,
    val contentWidth: Float,
    val contentHeight: Float,
    val pageWidth: Int = 0,
    val pageHeight: Int = 0,
    val crop: Crop = Crop.Whole,
    /** The side of the square the pixels fill. */
    val size: Int = MODEL_SIZE,
) {
    /** A spread: two pages side by side in one image. */
    val isSpread: Boolean get() = crop == Crop.Whole && pageWidth > pageHeight * 1.15f

    /** The picture area as a grey image (for finding gutters). */
    fun gray(): GrayImage {
        val w = contentWidth.toInt()
        val h = contentHeight.toInt()
        val x0 = padX.toInt()
        val y0 = padY.toInt()
        val luma = ByteArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val i = ((y0 + y) * size + x0 + x) * 3
            luma[y * w + x] = ((pixels[i] + 2f * pixels[i + 1] + pixels[i + 2]) / 4f * 255f).toInt().coerceIn(0, 255).toByte()
        }
        return GrayImage(w, h, luma)
    }
}

/** Where a page of [width] x [height] lands inside the model's square. */
fun letterbox(width: Int, height: Int, size: Int = MODEL_SIZE): FloatArray {
    val scale = min(size.toFloat() / width, size.toFloat() / height)
    val w = (width * scale).toInt().coerceIn(1, size)
    val h = (height * scale).toInt().coerceIn(1, size)
    return floatArrayOf(((size - w) / 2).toFloat(), ((size - h) / 2).toFloat(), w.toFloat(), h.toFloat())
}

/** One box the model proposed: corners as fractions of the model's square, and how sure it is that it's a panel. */
class Detection(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val score: Float)

/**
 * Reads a YOLO-style raw head: [channels] rows of [anchors] values each (row-major, one row per channel), where
 * channels 0..3 are the box centre and size as fractions of the square and channel [scoreChannel] is the panel score.
 * Keeps the boxes scoring at least [minScore], then drops the ones that mostly repeat a better one ([nmsIou]).
 */
object YoloHead {
    fun decode(head: FloatArray, channels: Int, anchors: Int, scoreChannel: Int = 4, minScore: Float, nmsIou: Float = 0.7f): List<Detection> {
        require(head.size >= channels * anchors) { "head has ${head.size} values, expected ${channels * anchors}" }
        val found = ArrayList<Detection>()
        for (i in 0 until anchors) {
            val score = head[scoreChannel * anchors + i]
            if (score < minScore) continue
            val cx = head[i]
            val cy = head[anchors + i]
            val w = head[2 * anchors + i]
            val h = head[3 * anchors + i]
            found += Detection(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2, score)
        }
        found.sortByDescending { it.score }
        val kept = ArrayList<Detection>()
        for (d in found) {
            val repeats = kept.any { k ->
                val iw = min(d.x2, k.x2) - max(d.x1, k.x1)
                val ih = min(d.y2, k.y2) - max(d.y1, k.y1)
                val inter = if (iw > 0f && ih > 0f) iw * ih else 0f
                val union = (d.x2 - d.x1) * (d.y2 - d.y1) + (k.x2 - k.x1) * (k.y2 - k.y1) - inter
                union > 0f && inter / union > nmsIou
            }
            if (!repeats) kept += d
        }
        return kept
    }
}

/** The page image at [path] (or its [crop]), prepared for the model; null if it can't be read. Blocking: call it off the main thread. */
expect fun loadModelInput(path: String, crop: Crop = Crop.Whole): ModelInput?

/** Runs the panel detector on a prepared page: the panel boxes it proposes (any score), or null when it isn't available. */
expect fun runPanelModel(input: ModelInput): List<Detection>?

/** Turning the model's raw proposals into the page's panels, in reading order. */
object PanelDetections {
    /** Panels smaller than this share of the page (or narrower than [MIN_SIDE]) are specks, not panels. */
    private const val MIN_AREA = 0.01f
    private const val MIN_SIDE = 0.04f

    fun panels(raw: List<Detection>, input: ModelInput, rightToLeft: Boolean, minScore: Float = MODEL_MIN_SCORE): List<Panel> =
        finish(boxes(raw, input, minScore), rightToLeft, spread = input.isSpread)

    /** The model's confident proposals as boxes on the page itself (fractions of it, clipped to it), specks dropped. */
    fun boxes(raw: List<Detection>, input: ModelInput, minScore: Float = MODEL_MIN_SCORE): List<Scored> = raw.asSequence()
        .filter { it.score >= minScore }
        .map { d ->
            fun x(v: Float) = (input.crop.left + (v * input.size - input.padX) / input.contentWidth * input.crop.width).coerceIn(0f, 1f)
            fun y(v: Float) = ((v * input.size - input.padY) / input.contentHeight).coerceIn(0f, 1f)
            Scored(Box(x(d.x1), y(d.y1), x(d.x2), y(d.y2)), d.score)
        }
        .filter { it.box.area >= MIN_AREA && it.box.width >= MIN_SIDE && it.box.height >= MIN_SIDE }
        .toList()

    /**
     * Proposals (possibly from several looks at the page) merged into its panels, in reading order. A [spread] is
     * two pages: each page's panels are read in turn, the right page first for manga.
     */
    fun finish(boxes: List<Scored>, rightToLeft: Boolean, spread: Boolean = false): List<Panel> {
        val found = clean(boxes)
        // One box covering most of the page is the page itself (a splash): nothing to guide through.
        if (found.size == 1 && found[0].box.area > 0.6f) return emptyList()
        val all = found.map { it.box }
        val ordered = if (spread) {
            val (rightPage, leftPage) = all.partition { (it.left + it.right) / 2f >= 0.5f }
            if (rightToLeft) order(rightPage, true) + order(leftPage, true) else order(leftPage, false) + order(rightPage, false)
        } else {
            order(all, rightToLeft)
        }
        return ordered.map { it.toPanel() }
    }

    data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
        val width get() = right - left
        val height get() = bottom - top
        val area get() = width * height

        fun overlap(o: Box): Float = max(0f, min(right, o.right) - max(left, o.left)) * max(0f, min(bottom, o.bottom) - max(top, o.top))

        fun toPanel() = Panel(left, top, right, bottom)
    }

    data class Scored(internal val box: Box, val score: Float)

    /**
     * The same panel proposed several times keeps its best box. And where a box is a slice of a bigger one (inside it,
     * and as tall or as wide as it), the model has seen both a panel and pieces of it: the bigger one stands, unless
     * it is far less certain. A smaller box inside a bigger one but not a slice of it is a panel of its own (an
     * inset, or a panel tucked into the corner of an irregular one), so both stay.
     */
    internal fun clean(boxes: List<Scored>): List<Scored> {
        val kept = mutableListOf<Scored>()
        for (b in boxes.sortedByDescending { it.score }) {
            val duplicate = kept.any { k ->
                val inter = b.box.overlap(k.box)
                inter / (b.box.area + k.box.area - inter) > 0.5f
            }
            if (!duplicate) kept += b
        }
        val dropped = HashSet<Int>()
        for (i in kept.indices) for (j in kept.indices) {
            if (i == j) continue
            val big = kept[i]
            val small = kept[j]
            if (big.box.area < small.box.area) continue
            val slice = small.box.height >= 0.9f * big.box.height || small.box.width >= 0.9f * big.box.width
            if (slice && big.box.overlap(small.box) >= 0.8f * small.box.area) {
                if (big.score >= 0.5f * small.score) dropped += j else dropped += i
            }
        }
        return kept.filterIndexed { i, _ -> i !in dropped }
    }

    /**
     * Reading order: rows top to bottom (boxes whose vertical extents overlap share a row), then columns within a row,
     * right to left for manga; repeated inside each group. Extents are trimmed by 15% first, so neighbours that
     * overlap a little (slanted panels) still separate.
     */
    internal fun order(boxes: List<Box>, rightToLeft: Boolean): List<Box> {
        if (boxes.size <= 1) return boxes
        val rows = groups(boxes) { (it.top + it.height * 0.15f) to (it.bottom - it.height * 0.15f) }
        if (rows.size > 1) return rows.flatMap { order(it, rightToLeft) }
        val columns = groups(boxes) { (it.left + it.width * 0.15f) to (it.right - it.width * 0.15f) }
        if (columns.size > 1) return (if (rightToLeft) columns.asReversed() else columns).flatMap { order(it, rightToLeft) }
        return boxes.sortedWith(compareBy<Box> { (it.top + it.bottom) / 2f }.thenBy { if (rightToLeft) -it.right else it.left })
    }

    private fun groups(boxes: List<Box>, extent: (Box) -> Pair<Float, Float>): List<List<Box>> {
        val out = mutableListOf<MutableList<Box>>()
        var end = Float.NEGATIVE_INFINITY
        for (b in boxes.sortedBy { extent(it).first }) {
            val (start, stop) = extent(b)
            if (out.isEmpty() || start >= end) {
                out += mutableListOf(b)
                end = stop
            } else {
                out.last() += b
                end = max(end, stop)
            }
        }
        return out
    }
}
