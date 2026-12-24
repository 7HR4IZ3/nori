package app.thraize.nori.core.ui

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Java can't keep a window out of screenshots and task switchers, so the option isn't offered. */
class DesktopPrivacyScreen : PrivacyScreen {
    override val supported: Boolean = false
    override fun setCover(on: Boolean) = Unit
}

/** No fingerprint or passcode prompt here: the app never locks, and the option isn't offered. */
class DesktopBiometrics : Biometrics {
    override val supported: Boolean = false
    override val available: Boolean = false
    override fun authenticate(reason: String, onResult: (Boolean) -> Unit) = onResult(true)
}

/** The window (and with it the taskbar button) shows whichever icon this says. */
class DesktopAppIconSwitcher : AppIconSwitcher {
    private val _noir = MutableStateFlow(false)
    val noir: StateFlow<Boolean> = _noir.asStateFlow()

    override fun setNoir(on: Boolean) {
        _noir.value = on
    }
}
