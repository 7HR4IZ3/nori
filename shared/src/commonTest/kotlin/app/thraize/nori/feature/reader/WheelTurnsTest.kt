package app.thraize.nori.feature.reader

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WheelTurnsTest {
    @Test
    fun oneClickOfAWheelIsOnePage() {
        val wheel = WheelTurns()
        assertEquals(1, wheel.turn(1f, 1_000))
        assertNull(wheel.turn(1f, 1_050)) // the same flick
        assertEquals(1, wheel.turn(1f, 1_400))
        assertEquals(-1, wheel.turn(-1f, 2_000))
    }

    @Test
    fun aTouchpadsSmallStepsAddUp() {
        val wheel = WheelTurns()
        assertNull(wheel.turn(0.3f, 1_000))
        assertNull(wheel.turn(0.3f, 1_016))
        assertNull(wheel.turn(0.2f, 1_032))
        assertEquals(1, wheel.turn(0.3f, 1_048))
    }

    @Test
    fun aPauseStartsOver() {
        val wheel = WheelTurns()
        assertNull(wheel.turn(0.6f, 1_000))
        assertNull(wheel.turn(0.6f, 2_000))
    }
}
