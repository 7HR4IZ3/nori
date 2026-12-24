package app.thraize.nori.core.ui

/** Asks the person holding the phone to prove it with Face ID / fingerprint, falling back to the device passcode. */
interface Biometrics {
    /** Whether this platform has such a prompt at all; where it hasn't, the lock setting isn't shown. */
    val supported: Boolean get() = true

    /** Whether the device has anything to check with (a passcode at least). Without it the app never locks, so nobody is locked out. */
    val available: Boolean

    /** Shows the system prompt; [onResult] is true when it passed. */
    fun authenticate(reason: String, onResult: (Boolean) -> Unit)
}

/** Always passes: tests, previews. */
object NoBiometrics : Biometrics {
    override val available: Boolean = false
    override fun authenticate(reason: String, onResult: (Boolean) -> Unit) = onResult(true)
}
