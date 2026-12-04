package app.thraize.nori.data.pages

import okio.BufferedSource
import okio.FileSystem
import okio.Path
import okio.buffer
import okio.use

data class ImageSize(val width: Int, val height: Int) {
    /** height / width: 1.4 for a typical manga page, 10+ for a long webtoon strip. */
    val aspect: Float get() = if (width > 0) height.toFloat() / width else 0f
}

/**
 * Reads an image's pixel size straight from its header, without decoding it. Used to tell normal pages
 * (which fit a screen) from very tall webtoon strips. Supports PNG, JPEG, WebP and GIF.
 */
object ImageSizes {
    fun read(fs: FileSystem, path: Path): ImageSize? = try {
        fs.source(path).buffer().use { read(it) }
    } catch (e: Exception) {
        null
    }

    fun read(source: BufferedSource): ImageSize? = try {
        val b0 = source.peek().readByte().toInt() and 0xFF
        val b1 = source.peek().apply { skip(1) }.readByte().toInt() and 0xFF
        when {
            b0 == 0x89 && b1 == 0x50 -> png(source)
            b0 == 0xFF && b1 == 0xD8 -> jpeg(source)
            b0 == 'R'.code && b1 == 'I'.code -> webp(source)
            b0 == 'G'.code && b1 == 'I'.code -> gif(source)
            else -> null
        }
    } catch (e: Exception) {
        null
    }

    private fun png(s: BufferedSource): ImageSize {
        s.skip(16) // signature (8) + IHDR length (4) + "IHDR" (4)
        return ImageSize(s.readInt(), s.readInt())
    }

    private fun gif(s: BufferedSource): ImageSize {
        s.skip(6)
        return ImageSize(s.readShortLe().toInt() and 0xFFFF, s.readShortLe().toInt() and 0xFFFF)
    }

    private fun jpeg(s: BufferedSource): ImageSize? {
        s.skip(2) // SOI
        while (true) {
            var b = s.readByte().toInt() and 0xFF
            if (b != 0xFF) continue
            while (b == 0xFF) b = s.readByte().toInt() and 0xFF // skip fill bytes
            val marker = b
            if (marker == 0xD8 || marker == 0x01 || marker in 0xD0..0xD7) continue // no payload
            if (marker == 0xD9 || marker == 0xDA) return null // end of image / start of scan: no SOF seen
            val length = s.readShort().toInt() and 0xFFFF
            val isFrame = marker in 0xC0..0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC
            if (isFrame) {
                s.skip(1) // sample precision
                val height = s.readShort().toInt() and 0xFFFF
                val width = s.readShort().toInt() and 0xFFFF
                return ImageSize(width, height)
            }
            s.skip((length - 2).toLong())
        }
    }

    private fun webp(s: BufferedSource): ImageSize? {
        s.skip(12) // "RIFF" + size + "WEBP"
        val kind = s.readUtf8(4)
        s.skip(4) // chunk size
        return when (kind) {
            "VP8 " -> {
                s.skip(6) // frame tag (3) + start code (3)
                val w = s.readShortLe().toInt() and 0x3FFF
                val h = s.readShortLe().toInt() and 0x3FFF
                ImageSize(w, h)
            }
            "VP8L" -> {
                s.skip(1) // signature byte 0x2F
                val bits = s.readIntLe()
                ImageSize((bits and 0x3FFF) + 1, ((bits shr 14) and 0x3FFF) + 1)
            }
            "VP8X" -> {
                s.skip(4) // flags + reserved
                val w = (s.readByte().toInt() and 0xFF) or ((s.readByte().toInt() and 0xFF) shl 8) or ((s.readByte().toInt() and 0xFF) shl 16)
                val h = (s.readByte().toInt() and 0xFF) or ((s.readByte().toInt() and 0xFF) shl 8) or ((s.readByte().toInt() and 0xFF) shl 16)
                ImageSize(w + 1, h + 1)
            }
            else -> null
        }
    }
}
