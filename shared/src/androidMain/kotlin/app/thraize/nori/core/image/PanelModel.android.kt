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
        Interpreter(buffer, Interpreter.Options().setNumThreads(2))
    }.getOrNull()
}

private val lock = Any()

/** Input: 1 x 640 x 640 x 3 floats. Output: up to 300 rows of x1, y1, x2, y2 (fractions), score, class (0 = panel). */
actual fun runPanelModel(input: ModelInput): List<Detection>? {
    val model = interpreter ?: return null
    return runCatching {
        val inBuffer = ByteBuffer.allocateDirect(input.pixels.size * 4).order(ByteOrder.nativeOrder())
        inBuffer.asFloatBuffer().put(input.pixels)
        val out = Array(1) { Array(300) { FloatArray(6) } }
        synchronized(lock) { model.run(inBuffer, out) }
        out[0].filter { it[5].toInt() == 0 && it[4] > 0.05f }.map { Detection(it[0], it[1], it[2], it[3], it[4]) }
    }.getOrNull()
}
