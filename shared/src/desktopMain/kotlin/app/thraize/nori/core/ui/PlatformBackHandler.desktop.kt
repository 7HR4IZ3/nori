package app.thraize.nori.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState

/** What Escape, Alt+Left and the mouse's back button do: the handler added last goes first, as with Android's back button. */
object DesktopBack {
    private val handlers = mutableListOf<() -> Unit>()

    /** @return false when there was nothing to go back from. */
    fun goBack(): Boolean {
        val handler = handlers.lastOrNull() ?: return false
        handler()
        return true
    }

    internal fun add(handler: () -> Unit) { handlers += handler }
    internal fun remove(handler: () -> Unit) { handlers -= handler }
}

@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) {
    val current by rememberUpdatedState(onBack)
    DisposableEffect(enabled) {
        val handler = { current() }
        if (enabled) DesktopBack.add(handler)
        onDispose { DesktopBack.remove(handler) }
    }
}
