package app.thraize.nori.data.pages

import app.thraize.nori.core.image.Tile
import app.thraize.nori.core.image.tilesFor
import kotlin.test.Test
import kotlin.test.assertEquals

class TileMathTest {
    @Test
    fun aTallStripIsCoveredByBandsWithNoGapsOrOverlap() {
        val tiles = tilesFor(10_000, 4096)

        assertEquals(listOf(Tile(0, 4096), Tile(4096, 4096), Tile(8192, 1808)), tiles)
        assertEquals(10_000, tiles.sumOf { it.height })
        assertEquals(tiles.map { it.top }, tiles.runningFold(0) { top, t -> top + t.height }.dropLast(1))
    }

    @Test
    fun anExactMultipleHasNoEmptyLastBandAndNonsenseGivesNothing() {
        assertEquals(listOf(Tile(0, 4096), Tile(4096, 4096)), tilesFor(8192, 4096))
        assertEquals(emptyList(), tilesFor(0))
        assertEquals(emptyList(), tilesFor(-5))
    }
}
