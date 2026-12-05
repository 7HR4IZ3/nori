package app.thraize.nori.core.ui

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * Android has no "change icon" call: the manifest declares two launcher aliases of the same activity (one with the
 * regular icon, one with the Noir icon) and exactly one of them is enabled at a time.
 */
class AndroidAppIconSwitcher(private val context: Context) : AppIconSwitcher {
    override fun setNoir(on: Boolean) {
        // Enable the new one before disabling the old one so the app always has a launcher entry.
        if (on) {
            set(NOIR, true)
            set(DEFAULT, false)
        } else {
            set(DEFAULT, true)
            set(NOIR, false)
        }
    }

    private fun set(alias: String, enabled: Boolean) {
        val component = ComponentName(context.packageName, "$NAMESPACE.$alias")
        val wanted = if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        try {
            val pm = context.packageManager
            if (pm.getComponentEnabledSetting(component) != wanted) {
                pm.setComponentEnabledSetting(component, wanted, PackageManager.DONT_KILL_APP)
            }
        } catch (e: Exception) {
            // A launcher that refuses the change leaves the icon as it was; the setting itself still applies.
        }
    }

    private companion object {
        /** The manifest namespace the aliases' class names are relative to. */
        const val NAMESPACE = "app.thraize.nori"
        const val DEFAULT = "LauncherDefault"
        const val NOIR = "LauncherNoir"
    }
}
