package app.thraize.nori.core.image

import coil3.Extras
import coil3.decode.Decoder

/**
 * Very tall webtoon pages (taller than the GPU's maximum texture, ~8k px) can't be drawn as one bitmap, and
 * shrinking them to fit throws away detail. Instead such a page is shown as a stack of strips, each decoded from its
 * own horizontal band of the file. [Tile] is one band; the platform decoder reads just that region.
 */
data class Tile(val top: Int, val height: Int)

/** Height of one band, in source pixels: comfortably under every GPU's texture limit and cheap to decode. */
const val TILE_HEIGHT_PX = 4096

/** Pages taller than this (in source pixels) are tiled; anything shorter decodes whole, as before. */
const val TILE_PAGES_ABOVE_PX = 8000

/** The bands covering [heightPx], top to bottom; the last may be shorter. Empty for a non-positive height. */
fun tilesFor(heightPx: Int, tileHeight: Int = TILE_HEIGHT_PX): List<Tile> {
    if (heightPx <= 0 || tileHeight <= 0) return emptyList()
    return (0 until heightPx step tileHeight).map { top -> Tile(top, minOf(tileHeight, heightPx - top)) }
}

/** Set on an image request to decode only that band of the file. */
val RegionKey = Extras.Key<Tile?>(default = null)

/** The platform's region-capable decoder, or null where none is available. It only acts on requests that carry [RegionKey]. */
expect fun regionDecoderFactory(): Decoder.Factory?
