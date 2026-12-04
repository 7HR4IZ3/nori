package app.thraize.nori.core.image

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DecodeResult
import coil3.decode.Decoder
import coil3.decode.ImageSource
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

actual fun regionDecoderFactory(): Decoder.Factory? = Decoder.Factory { result, options, _ ->
    val tile = options.extras[RegionKey] ?: return@Factory null
    RegionDecoder(result.source, tile)
}

/** Decodes one horizontal band of a file with [BitmapRegionDecoder], so a 30,000 px strip never exists as one bitmap. */
private class RegionDecoder(private val source: ImageSource, private val tile: Tile) : Decoder {
    @Suppress("DEPRECATION")
    override suspend fun decode(): DecodeResult? = withContext(Dispatchers.IO) {
        val file = source.fileOrNull()?.toFile() ?: return@withContext null
        val decoder = BitmapRegionDecoder.newInstance(file.path, false) ?: return@withContext null
        try {
            val bottom = minOf(tile.top + tile.height, decoder.height)
            if (tile.top >= bottom) return@withContext null
            val bitmap = decoder.decodeRegion(
                Rect(0, tile.top, decoder.width, bottom),
                BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 },
            ) ?: return@withContext null
            DecodeResult(image = bitmap.asImage(), isSampled = false)
        } finally {
            decoder.recycle()
        }
    }
}
