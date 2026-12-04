package app.thraize.nori.core.util

import app.thraize.nori.data.downloads.DownloadManager
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import org.koin.mp.KoinPlatform
import platform.Foundation.NSNotificationCenter

/**
 * What Swift needs to keep downloads going when the app leaves the screen: how many chapters are still being saved,
 * a notification whenever that number changes (so a background task can end the moment the queue empties), and
 * resume / pause for the BackgroundTasks processing task.
 */
object DownloadsBridge {
    const val NOTIFICATION = "NoriDownloadsPending"

    private val manager: DownloadManager get() = KoinPlatform.getKoin().get()
    private var observing = false

    fun pendingCount(): Int = manager.pending.value

    fun resume() = manager.resumeAll()

    fun pause() = manager.pauseAll()

    /** Starts posting [NOTIFICATION] (userInfo `count`) whenever the pending number changes. Safe to call more than once. */
    fun startObserving() {
        if (observing) return
        observing = true
        MainScope().launch {
            manager.pending.collect { count ->
                NSNotificationCenter.defaultCenter.postNotificationName(NOTIFICATION, null, mapOf("count" to count))
            }
        }
    }
}
