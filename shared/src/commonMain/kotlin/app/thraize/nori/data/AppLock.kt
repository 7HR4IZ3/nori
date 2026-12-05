package app.thraize.nori.data

import app.thraize.nori.core.ui.Biometrics
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * The Noir lock: with Noir mode and "Lock" both on, the app opens behind Face ID (or the device passcode) and locks
 * again when you come back after more than a few seconds away. A quick trip to another app does not make you unlock
 * twice. A device with nothing to check with never locks, so nobody can be shut out.
 */
class AppLock(
    private val settings: Settings,
    private val biometrics: Biometrics,
    private val grace: Duration = 8.seconds,
    private val timeSource: TimeSource = TimeSource.Monotonic,
) {
    private val _locked = MutableStateFlow(shouldLock())
    val locked: StateFlow<Boolean> = _locked.asStateFlow()

    private var leftAt: TimeMark? = null

    private fun shouldLock(): Boolean = settings.current.noir && settings.current.noirLock && biometrics.available

    fun onBackground() {
        leftAt = timeSource.markNow()
    }

    fun onForeground() {
        val away = leftAt?.elapsedNow() ?: return
        leftAt = null
        if (away > grace && shouldLock()) _locked.value = true
    }

    /** Asks for the proof; the app opens when it passes. */
    fun unlock(reason: String = "Unlock Nori") {
        if (!_locked.value) return
        biometrics.authenticate(reason) { ok -> if (ok) _locked.value = false }
    }
}
