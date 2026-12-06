package app.thraize.nori.core.image

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlin.math.max

actual fun decodeGray(path: String, maxSide: Int): GrayImage? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    // Let the decoder skip most pixels (powers of two), then scale the rest of the way smoothly.
    var sample = 1
    while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
    val decoded = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
    val scale = minOf(1f, maxSide.toFloat() / max(decoded.width, decoded.height))
    val bitmap = if (scale < 1f) {
        Bitmap.createScaledBitmap(decoded, max(1, (decoded.width * scale).toInt()), max(1, (decoded.height * scale).toInt()), true)
    } else decoded
    val w = bitmap.width
    val h = bitmap.height
    val pixels = IntArray(w * h)
    bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
    if (bitmap !== decoded) bitmap.recycle()
    decoded.recycle()
    GrayImage(w, h, ByteArray(w * h) { i ->
        val p = pixels[i]
        (((p shr 16 and 0xFF) + 2 * (p shr 8 and 0xFF) + (p and 0xFF)) / 4).toByte()
    })
}.getOrNull()
