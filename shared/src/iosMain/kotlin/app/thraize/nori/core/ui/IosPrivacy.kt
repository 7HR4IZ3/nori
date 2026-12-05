package app.thraize.nori.core.ui

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSUserDefaults
import platform.LocalAuthentication.LAContext
import platform.LocalAuthentication.LAPolicyDeviceOwnerAuthentication

/** Swift (`PrivacyCover.swift`) puts a blank cover over the window as the app goes to the background, when this flag is set. */
class IosPrivacyScreen : PrivacyScreen {
    override fun setCover(on: Boolean) {
        NSUserDefaults.standardUserDefaults.setBool(on, forKey = "nori.privacy.cover")
    }
}

/** Face ID / Touch ID, falling back to the device passcode. */
@OptIn(ExperimentalForeignApi::class)
class IosBiometrics : Biometrics {
    override val available: Boolean get() = LAContext().canEvaluatePolicy(LAPolicyDeviceOwnerAuthentication, error = null)

    override fun authenticate(reason: String, onResult: (Boolean) -> Unit) {
        LAContext().evaluatePolicy(LAPolicyDeviceOwnerAuthentication, localizedReason = reason) { success, _ ->
            NSOperationQueue.mainQueue.addOperationWithBlock { onResult(success) }
        }
    }
}
