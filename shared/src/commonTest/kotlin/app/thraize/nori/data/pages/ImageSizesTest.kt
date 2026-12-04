package app.thraize.nori.data.pages

import okio.Buffer
import okio.ByteString.Companion.decodeHex
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ImageSizesTest {
    private fun read(hex: String) = ImageSizes.read(Buffer().write(hex.replace(" ", "").decodeHex()))

    @Test
    fun readsPng() {
        // signature, IHDR length, "IHDR", width 720, height 9995
        val png = "89504E470D0A1A0A 0000000D 49484452 000002D0 0000270B"
        assertEquals(ImageSize(720, 9995), read(png))
    }

    @Test
    fun readsJpegPastOtherSegments() {
        // SOI, an APP0 segment (length 16), then SOF0: height 1280 (0500), width 800 (0320)
        val jpeg = "FFD8 FFE0 0010 4A46494600010100000100010000 FFC0 0011 08 0500 0320 03"
        assertEquals(ImageSize(800, 1280), read(jpeg))
    }

    @Test
    fun readsWebpLossless() {
        // RIFF, size, WEBP, "VP8L", chunk size, 0x2F, then (w-1)=799 and (h-1)=1279 packed little-endian
        val w = 799
        val h = 1279
        val bits = w or (h shl 14)
        val le = (0..3).joinToString("") { ((bits shr (8 * it)) and 0xFF).toString(16).padStart(2, '0') }
        assertEquals(ImageSize(800, 1280), read("52494646 00000000 57454250 5650384C 05000000 2F $le"))
    }

    @Test
    fun readsWebpExtended() {
        // VP8X: flags(1) reserved(3) then canvas width-1 and height-1 as 24-bit little-endian
        val webp = "52494646 00000000 57454250 56503858 0A000000 00 000000 1F0300 FF0400"
        assertEquals(ImageSize(800, 1280), read(webp))
    }

    @Test
    fun aspectTellsPagesFromStrips() {
        assertTrue(ImageSize(720, 1030).aspect < 1.6f) // a normal page
        assertTrue(ImageSize(720, 9995).aspect > 10f) // a long strip
    }

    @Test
    fun unknownDataIsNull() {
        assertNull(read("00 01 02 03 04 05 06 07"))
        assertNull(read(""))
    }
}
