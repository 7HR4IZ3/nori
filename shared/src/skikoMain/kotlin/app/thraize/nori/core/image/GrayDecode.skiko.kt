package app.thraize.nori.core.image

import okio.FileSystem
import okio.Path.Companion.toPath
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect
import kotlin.math.max

actual fun decodeGray(path: String, maxSide: Int): GrayImage? = runCatching {
    val bytes = FileSystem.SYSTEM.read(path.toPath()) { readByteArray() }
    val image = Image.makeFromEncoded(bytes)
    val scale = minOf(1f, maxSide.toFloat() / max(image.width, image.height))
    val w = max(1, (image.width * scale).toInt())
    val h = max(1, (image.height * scale).toInt())
    val bitmap = Bitmap()
    bitmap.allocN32Pixels(w, h)
    val canvas = Canvas(bitmap)
    // Smooth downscaling, so thin panel borders survive as grey lines instead of vanishing between samples.
    canvas.drawImageRect(
        image,
        Rect.makeWH(image.width.toFloat(), image.height.toFloat()),
        Rect.makeWH(w.toFloat(), h.toFloat()),
        FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR),
        null,
        true,
    )
    canvas.close()
    val rgba = bitmap.readPixels() ?: return null
    bitmap.close()
    image.close()
    // Four bytes a pixel (BGRA or RGBA: the weights below treat red and blue alike, so the order doesn't matter).
    GrayImage(w, h, ByteArray(w * h) { i ->
        val o = i * 4
        (((rgba[o].toInt() and 0xFF) + 2 * (rgba[o + 1].toInt() and 0xFF) + (rgba[o + 2].toInt() and 0xFF)) / 4).toByte()
    })
}.getOrNull()
