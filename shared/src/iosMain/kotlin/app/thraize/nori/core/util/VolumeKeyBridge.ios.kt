package app.thraize.nori.core.util

import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSProcessInfo

/**
 * iOS has no key event for the volume buttons, so Swift (`VolumeKeys.swift`) watches the system volume while the reader
 * asks for it, turns each press into a "volume up / down" notification and puts the volume back. This side tells Swift
 * when to listen (the reader is open and the setting is on) and hands each press to [ReaderKeys].
 *
 * The payloads are plain strings: a number or Boolean crossing from Swift arrives as an NSNumber, which Kotlin/Native
 * does not reliably treat as a Kotlin Boolean (and a press that fails that cast is silently lost).
 */
fun startVolumeKeyBridge() {
    ReaderKeys.supported = true
    val center = NSNotificationCenter.defaultCenter
    ReaderKeys.onCapturingChanged = { on ->
        println("NORI_VOLUME capturing=$on")
        center.postNotificationName(CAPTURE_EVENT, `object` = null, userInfo = mapOf<Any?, Any?>("state" to if (on) "on" else "off"))
    }
    center.addObserverForName(name = KEY_EVENT, `object` = null, queue = NSOperationQueue.mainQueue) { note ->
        val direction = note?.userInfo?.get("direction") as? String
        println("NORI_VOLUME key=$direction capturing=${ReaderKeys.capturing}")
        if (direction != null) ReaderKeys.onVolumeKey(volumeUp = direction == "up")
    }
    runSelfTestIfRequested()
}

/**
 * Diagnostics for device builds: launch with `NORI_VOLUME_SELFTEST=1` and the reader's "capture" is switched on for a
 * few seconds while Swift nudges the system volume up and down itself, printing what arrived at every step, so the whole
 * path can be checked without a hardware press.
 */
private fun runSelfTestIfRequested() {
    if (NSProcessInfo.processInfo.environment["NORI_VOLUME_SELFTEST"] == null) return
    MainScope().launch {
        launch { ReaderKeys.steps.collect { println("NORI_VOLUME page step emitted: $it") } }
        delay(4_000)
        println("NORI_VOLUME selftest: turning capture on")
        ReaderKeys.capturing = true
        delay(10_000)
        println("NORI_VOLUME selftest: turning capture off")
        ReaderKeys.capturing = false
    }
}

private const val CAPTURE_EVENT = "NoriVolumeCapture"
private const val KEY_EVENT = "NoriVolumeKey"
