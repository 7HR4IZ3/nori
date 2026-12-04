package app.thraize.nori.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Lets a screen ask the app shell to tuck the bottom dock away while it shows something that must
 * own the whole screen (a bottom sheet with an Apply button, a dialog). The dock is drawn by the
 * shell above every tab, so a sheet inside a tab can't otherwise get out from under it.
 */
class DockController {
    private var requests by mutableIntStateOf(0)

    val hidden: Boolean get() = requests > 0

    internal fun request() { requests++ }
    internal fun release() { requests-- }
}

val LocalDockController = staticCompositionLocalOf<DockController?> { null }

/** While [active] is true, the dock is hidden. Safe to use anywhere; does nothing outside the app shell. */
@Composable
fun HideDockWhile(active: Boolean) {
    val controller = LocalDockController.current
    DisposableEffect(controller, active) {
        if (active) controller?.request()
        onDispose { if (active) controller?.release() }
    }
}
