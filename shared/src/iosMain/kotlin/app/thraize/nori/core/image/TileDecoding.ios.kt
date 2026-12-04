package app.thraize.nori.core.image

import coil3.asImage
import coil3.decode.DecodeResult
import coil3.decode.Decoder
import coil3.decode.ImageSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Image
import org.jetbrains.skia.Rect

actual fun regionDecoderFactory(): Decoder.Factory? = Decoder.Factory { result, options, _ ->
    val tile = options.extras[RegionKey] ?: return@Factory null
    RegionDecoder(result.source, tile)
}

/**
 * Decodes one horizontal band of a file: the encoded image is drawn band-by-band into a CPU bitmap, so no
 * texture ever has to hold the whole strip.
 */
private class RegionDecoder(private val source: ImageSource, private val tile: Tile) : Decoder {
    override suspend fun decode(): DecodeResult? = withContext(Dispatchers.Default) {
        val image = Image.makeFromEncoded(source.source().readByteArray())
        val bottom = minOf(tile.top + tile.height, image.height)
        if (tile.top >= bottom) return@withContext null
        val bandHeight = bottom - tile.top
        val bitmap = Bitmap()
        bitmap.allocN32Pixels(image.width, bandHeight)
        val canvas = Canvas(bitmap)
        canvas.drawImageRect(
            image,
            Rect.makeXYWH(0f, tile.top.toFloat(), image.width.toFloat(), bandHeight.toFloat()),
            Rect.makeWH(image.width.toFloat(), bandHeight.toFloat()),
        )
        canvas.close()
        DecodeResult(image = bitmap.asImage(), isSampled = false)
    }
}
