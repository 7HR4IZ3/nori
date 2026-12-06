package app.thraize.nori.core.image

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max

/** ShadowB (segmentation, int8 TFLite) looks at 1024 x 1024 and is best at about this score on chapter-362 pages. */
actual val MODEL_SIZE: Int = 1024
actual val MODEL_MIN_SCORE: Float = 0.25f

actual fun loadModelInput(path: String, crop: Crop): ModelInput? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    // Skip most pixels while decoding (powers of two), then scale the rest of the way smoothly.
    var sample = 1
    while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MODEL_SIZE) sample *= 2
    val decoded = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
    val (padX, padY, w, h) = letterbox((bounds.outWidth * crop.width).toInt().coerceAtLeast(1), bounds.outHeight).toList()
    val square = Bitmap.createBitmap(MODEL_SIZE, MODEL_SIZE, Bitmap.Config.ARGB_8888)
    Canvas(square).apply {
        drawColor(Color.rgb(MODEL_PAD, MODEL_PAD, MODEL_PAD))
        val to = Rect(padX.toInt(), padY.toInt(), (padX + w).toInt(), (padY + h).toInt())
        val from = Rect((decoded.width * crop.left).toInt(), 0, (decoded.width * crop.right).toInt(), decoded.height)
        drawBitmap(decoded, from, to, Paint(Paint.FILTER_BITMAP_FLAG))
    }
    decoded.recycle()
    val argb = IntArray(MODEL_SIZE * MODEL_SIZE)
    square.getPixels(argb, 0, MODEL_SIZE, 0, 0, MODEL_SIZE, MODEL_SIZE)
    square.recycle()
    val pixels = FloatArray(argb.size * 3)
    for (i in argb.indices) {
        val p = argb[i]
        pixels[i * 3] = (p shr 16 and 0xFF) / 255f
        pixels[i * 3 + 1] = (p shr 8 and 0xFF) / 255f
        pixels[i * 3 + 2] = (p and 0xFF) / 255f
    }
    ModelInput(pixels, padX, padY, w, h, bounds.outWidth, bounds.outHeight, crop)
}.getOrNull()

/** The TFLite interpreter, loaded once from the library's resources; null if that fails. Not thread-safe: use under [lock]. */
private val interpreter: Interpreter? by lazy {
    runCatching {
        val bytes = Interpreter::class.java.classLoader!!
            .getResourceAsStream("app/thraize/nori/models/panel_detector.tflite")!!
            .use { it.readBytes() }
        val buffer = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).put(bytes).apply { rewind() }
        Interpreter(buffer, Interpreter.Options().setNumThreads(4))
    }.getOrNull()
}

private val lock = Any()

private const val HEAD_CHANNELS = 39 // 4 box values, 3 class scores (panel first), 32 mask coefficients
private const val HEAD_ANCHORS = 21504

// Reused between pages (guarded by lock): the input is 12 MB and the head 3 MB.
private var inBuffer: ByteBuffer? = null
private val head = Array(1) { Array(HEAD_CHANNELS) { FloatArray(HEAD_ANCHORS) } }
private val flat = FloatArray(HEAD_CHANNELS * HEAD_ANCHORS)

/**
 * Input: 1 x 3 x 1024 x 1024 floats (channels first). Output 0: 1 x 39 x 21504, the raw head: every anchor's box
 * (centre and size, fractions) and scores. The mask output is ignored; boxes are all the guide needs.
 */
actual fun runPanelModel(input: ModelInput): List<Detection>? {
    val model = interpreter ?: return null
    return runCatching {
        synchronized(lock) {
            val n = input.size * input.size
            val buffer = (inBuffer ?: ByteBuffer.allocateDirect(n * 3 * 4).order(ByteOrder.nativeOrder()).also { inBuffer = it }).apply { clear() }
            val floats = buffer.asFloatBuffer()
            val pixels = input.pixels
            for (c in 0 until 3) for (i in 0 until n) floats.put(pixels[i * 3 + c])
            model.runForMultipleInputsOutputs(arrayOf<Any>(buffer), mapOf<Int, Any>(0 to head))
            for (c in 0 until HEAD_CHANNELS) head[0][c].copyInto(flat, c * HEAD_ANCHORS)
            YoloHead.decode(flat, HEAD_CHANNELS, HEAD_ANCHORS, scoreChannel = 4, minScore = 0.1f, nmsIou = 0.7f)
        }
    }.getOrNull()
}
