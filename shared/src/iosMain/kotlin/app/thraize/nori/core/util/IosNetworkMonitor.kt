package app.thraize.nori.core.util

import platform.Foundation.NSUserDefaults

/**
 * Swift (`NetworkWatcher.swift`) watches the connection with NWPathMonitor and keeps this flag in UserDefaults: true on
 * cellular, a personal hotspot or Low Data Mode. Until it has said anything the connection counts as metered.
 */
class IosNetworkMonitor : NetworkMonitor {
    override fun isMetered(): Boolean {
        val defaults = NSUserDefaults.standardUserDefaults
        return if (defaults.objectForKey(KEY) == null) true else defaults.boolForKey(KEY)
    }

    private companion object {
        const val KEY = "nori.network.metered"
    }
}
