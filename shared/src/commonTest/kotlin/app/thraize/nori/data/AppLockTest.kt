package app.thraize.nori.data

import app.thraize.nori.core.ui.Biometrics
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

class AppLockTest {
    private class Fingers(override val available: Boolean = true, var passes: Boolean = true) : Biometrics {
        var asked = 0
        override fun authenticate(reason: String, onResult: (Boolean) -> Unit) { asked++; onResult(passes) }
    }

    /** A clock the test moves by hand. */
    private class Clock : TimeSource {
        var now: Duration = Duration.ZERO
        override fun markNow(): TimeMark = object : TimeMark {
            private val start = now
            override fun elapsedNow(): Duration = now - start
            override fun plus(duration: Duration): TimeMark = this
            override fun minus(duration: Duration): TimeMark = this
        }
    }

    private fun settings(noir: Boolean, lock: Boolean) = settingsForTest().also { s -> s.update { it.copy(noir = noir, noirLock = lock) } }

    @Test
    fun itOnlyLocksWhenNoirAndLockAreBothOnAndTheDeviceCanCheck() {
        assertTrue(AppLock(settings(noir = true, lock = true), Fingers()).locked.value)
        assertFalse(AppLock(settings(noir = true, lock = false), Fingers()).locked.value)
        assertFalse(AppLock(settings(noir = false, lock = true), Fingers()).locked.value)
        // Nothing to check with: never lock anyone out.
        assertFalse(AppLock(settings(noir = true, lock = true), Fingers(available = false)).locked.value)
    }

    @Test
    fun unlockingOpensTheAppOnlyWhenTheCheckPasses() {
        val fingers = Fingers(passes = false)
        val lock = AppLock(settings(noir = true, lock = true), fingers)

        lock.unlock()
        assertTrue(lock.locked.value)

        fingers.passes = true
        lock.unlock()
        assertFalse(lock.locked.value)
        assertEquals(2, fingers.asked)
    }

    @Test
    fun aQuickTripAwayDoesNotLockButALongOneDoes() {
        val clock = Clock()
        val lock = AppLock(settings(noir = true, lock = true), Fingers(), grace = 8.seconds, timeSource = clock)
        lock.unlock()
        assertFalse(lock.locked.value)

        lock.onBackground(); clock.now += 3.seconds; lock.onForeground()
        assertFalse(lock.locked.value)

        lock.onBackground(); clock.now += 30.seconds; lock.onForeground()
        assertTrue(lock.locked.value)
    }
}
