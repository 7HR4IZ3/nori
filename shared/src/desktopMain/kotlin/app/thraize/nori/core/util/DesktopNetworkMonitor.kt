package app.thraize.nori.core.util

/** Computers are taken to be on Wi-Fi or a cable: Java can't ask the system whether a connection is metered. */
class DesktopNetworkMonitor : NetworkMonitor {
    override fun isMetered(): Boolean = false
}
