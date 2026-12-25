package app.thraize.nori.core.image

import coil3.asImage
import coil3.decode.DecodeResult
import coil3.decode.Decoder
import coil3.decode.ImageSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
 * The strips being cut up right now. A tall page asks for all its bands at once, and decoding the file for each of them cost
 * that much again in time and in memory. Here it is decoded once, shared while any band is being cut, and then let go.
 */
private object Strips {
    private class Strip {
        val lock = Mutex()
        var pixels: Image? = null
        var users = 0
    }

    private val lock = Mutex()
    private val open = mutableMapOf<String, Strip>()

    suspend fun <T> use(key: String, decode: () -> Image, cut: (Image) -> T): T {
        val strip = lock.withLock { open.getOrPut(key) { Strip() }.also { it.users++ } }
        try {
            return cut(strip.lock.withLock { strip.pixels ?: decode().also { strip.pixels = it } })
        } finally {
            withContext(NonCancellable) { lock.withLock { if (--strip.users == 0) open.remove(key) } }
        }
    }
}

/** Every pixel of the file, decoded now rather than each time a part of it is drawn. */
private fun decodeWhole(bytes: ByteArray): Image {
    val encoded = Image.makeFromEncoded(bytes)
    return try {
        Image.makeFromBitmap(Bitmap.makeFromImage(encoded).setImmutable())
    } finally {
        encoded.close()
    }
}

/**
 * Decodes one horizontal band of a file into a CPU bitmap of its own, so no texture ever has to hold the whole strip.
 */
private class RegionDecoder(private val source: ImageSource, private val tile: Tile) : Decoder {
    override suspend fun decode(): DecodeResult? = withContext(Dispatchers.Default) {
        // Without a file to name it by, a strip can't be shared: every band then decodes for itself, under a key of its own.
        val key = source.fileOrNull()?.toString() ?: "unnamed:${source.hashCode()}:${tile.top}"
        Strips.use(key, decode = { decodeWhole(source.source().readByteArray()) }) { image -> cut(image) }
    }

    private fun cut(image: Image): DecodeResult? {
        val bottom = minOf(tile.top + tile.height, image.height)
        if (tile.top >= bottom) return null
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
        return DecodeResult(image = bitmap.asImage(), isSampled = false)
    }
}
