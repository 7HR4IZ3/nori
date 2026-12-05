package app.thraize.nori.core.util

import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * Hardware page-turn keys (the volume buttons). The platform activity reports key presses here; the reader
 * says whether it is open and wants them. Nothing is consumed unless both are true, so the volume keys keep their
 * normal job everywhere else.
 */
object ReaderKeys {
    /** True on platforms that can deliver the keys (set by the Android activity, and by the iOS bridge). */
    var supported: Boolean = false

    /** The reader is on screen and the setting is on. */
    var capturing: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            onCapturingChanged?.invoke(value)
        }

    /** Platforms that must switch something on only while keys are wanted (iOS listens to the system volume then). */
    var onCapturingChanged: ((Boolean) -> Unit)? = null

    /** +1 = next page, -1 = previous. */
    val steps = MutableSharedFlow<Int>(extraBufferCapacity = 4)

    /** Called by the platform on a volume key press. Returns true when the press was used (so the OS must not change the volume). */
    fun onVolumeKey(volumeUp: Boolean): Boolean {
        if (!capturing) return false
        steps.tryEmit(if (volumeUp) -1 else 1) // volume down = forward, like most readers
        return true
    }
}
