package app.thraize.nori.core.ui

import platform.UIKit.UIApplication
import platform.UIKit.alternateIconName
import platform.UIKit.setAlternateIconName
import platform.UIKit.supportsAlternateIcons

/** Picks the "AppIconNoir" alternate icon from the asset catalog, or goes back to the primary one. iOS shows its own notice. */
class IosAppIconSwitcher : AppIconSwitcher {
    override fun setNoir(on: Boolean) {
        val app = UIApplication.sharedApplication
        if (!app.supportsAlternateIcons) return
        val wanted = if (on) NOIR_ICON else null
        if (app.alternateIconName == wanted) return
        app.setAlternateIconName(wanted) { _ -> }
    }

    private companion object {
        const val NOIR_ICON = "AppIconNoir"
    }
}
