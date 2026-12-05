package app.thraize.nori.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import platform.UIKit.UIApplication
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIWindow

@Composable
actual fun SystemBarsEffect(darkTheme: Boolean, followSystem: Boolean) {
    SideEffect {
        // Forcing the window's interface style makes the status bar text follow Nori's theme even when it differs from
        // the device setting. For "System" the override is released instead, so the window (and with it the theme
        // the app reads) follows the device again, including when it switches at sunset.
        val window = UIApplication.sharedApplication.windows.firstOrNull() as? UIWindow
        window?.overrideUserInterfaceStyle = when {
            followSystem -> UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified
            darkTheme -> UIUserInterfaceStyle.UIUserInterfaceStyleDark
            else -> UIUserInterfaceStyle.UIUserInterfaceStyleLight
        }
    }
}
