package app.thraize.nori.core.util

/** What kind of connection the device is on, so background-style downloads can stay off mobile data. */
interface NetworkMonitor {
    /** True on mobile data, a hotspot or anything else the system calls expensive or metered. Unknown counts as metered. */
    fun isMetered(): Boolean
}
