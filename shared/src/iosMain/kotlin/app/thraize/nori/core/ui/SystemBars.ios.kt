package app.thraize.nori.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import platform.UIKit.UIApplication
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIWindow

@Composable
actual fun SystemBarsEffect(darkTheme: Boolean) {
    SideEffect {
        // Forcing the window's interface style makes the status bar text follow Nori's theme
        // even when it differs from the device setting.
        val window = UIApplication.sharedApplication.windows.firstOrNull() as? UIWindow
        window?.overrideUserInterfaceStyle =
            if (darkTheme) UIUserInterfaceStyle.UIUserInterfaceStyleDark else UIUserInterfaceStyle.UIUserInterfaceStyleLight
    }
}
