package app.thraize.nori.core.util

import kotlinx.coroutines.flow.MutableStateFlow

/** Whether the app is on screen. The platform keeps it up to date (the Android activity, an iOS notification observer). */
object AppLifecycle {
    val inForeground = MutableStateFlow(true)
}
