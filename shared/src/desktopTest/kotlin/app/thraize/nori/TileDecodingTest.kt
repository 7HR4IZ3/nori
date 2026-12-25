package app.thraize.nori

import app.thraize.nori.core.image.RegionKey
import app.thraize.nori.core.image.regionDecoderFactory
import app.thraize.nori.core.image.tilesFor
import coil3.BitmapImage
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.size.Size
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class TileDecodingTest {
    /** A tall page of stripes that are all different, so a band cut from the wrong rows shows. */
    private fun strip(width: Int, height: Int): File {
        val bitmap = Bitmap().apply { allocN32Pixels(width, height) }
        val canvas = Canvas(bitmap)
        for (y in 0 until height step 100) {
            val paint = Paint().apply { color = (0xFF000000 or (y * 2654435761L and 0xFFFFFF)).toInt() }
            canvas.drawRect(Rect.makeXYWH((y / 100 % 7).toFloat(), y.toFloat(), width.toFloat(), 100f), paint)
        }
        canvas.close()
        val png = Image.makeFromBitmap(bitmap).encodeToData(EncodedImageFormat.PNG)!!.bytes
        return File.createTempFile("strip", ".png").apply { deleteOnExit(); writeBytes(png) }
    }

    @Test
    fun bandsAskedForTogetherMatchTheWholePage() = runBlocking {
        val file = strip(width = 120, height = 10_000)
        val whole = Bitmap.makeFromImage(Image.makeFromEncoded(file.readBytes()))
        val context = PlatformContext.INSTANCE
        val loader = ImageLoader.Builder(context).components { add(regionDecoderFactory()!!) }.build()
        val tiles = tilesFor(10_000)
        // Twice over, so a strip that has been let go is decoded again correctly.
        repeat(2) {
            val bands = coroutineScope {
                tiles.map { tile ->
                    async {
                        val request = ImageRequest.Builder(context).data("file://${file.path}").size(Size.ORIGINAL)
                            .memoryCachePolicy(CachePolicy.DISABLED).apply { extras[RegionKey] = tile }.build()
                        assertIs<BitmapImage>(assertIs<SuccessResult>(loader.execute(request)).image).bitmap
                    }
                }.awaitAll()
            }
            tiles.zip(bands).forEach { (tile, band) ->
                assertEquals(tile.height, band.height)
                for (y in 0 until tile.height step 37) for (x in 0 until 120 step 11) {
                    assertEquals(whole.getColor(x, tile.top + y), band.getColor(x, y), "band at ${tile.top}, pixel $x,$y")
                }
            }
        }
    }
}
