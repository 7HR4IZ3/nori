package app.thraize.nori.core.util

import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIApplicationDidEnterBackgroundNotification
import platform.UIKit.UIApplicationWillEnterForegroundNotification

/**
 * Tells [AppLifecycle] when the app goes to the background and comes back. (Not the "resign active" pair: the Face ID
 * prompt and the app switcher both trigger that without the app ever leaving.)
 */
fun startLifecycleBridge() {
    val center = NSNotificationCenter.defaultCenter
    center.addObserverForName(UIApplicationDidEnterBackgroundNotification, `object` = null, queue = NSOperationQueue.mainQueue) {
        AppLifecycle.inForeground.value = false
    }
    center.addObserverForName(UIApplicationWillEnterForegroundNotification, `object` = null, queue = NSOperationQueue.mainQueue) {
        AppLifecycle.inForeground.value = true
    }
}
