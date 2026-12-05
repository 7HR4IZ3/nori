package app.thraize.nori.core.ui

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts

/** The current activity, for the few things that need its window. Set while it exists. */
object ActivityHolder {
    var activity: Activity? = null
}

/** FLAG_SECURE: the window is blanked in recents and cannot be screenshotted or recorded. */
class AndroidPrivacyScreen : PrivacyScreen {
    override fun setCover(on: Boolean) {
        val activity = ActivityHolder.activity ?: return
        activity.runOnUiThread {
            if (on) activity.window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
            else activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}

/** The device credential prompt (PIN, pattern, password, or biometrics where the device offers them), with no extra libraries. */
class AndroidBiometrics(private val context: Context) : Biometrics {
    private var launcher: ActivityResultLauncher<Intent>? = null
    private var pending: ((Boolean) -> Unit)? = null

    private val keyguard get() = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager

    override val available: Boolean get() = keyguard.isDeviceSecure

    fun attach(activity: ComponentActivity) {
        launcher = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val done = pending
            pending = null
            done?.invoke(result.resultCode == Activity.RESULT_OK)
        }
    }

    override fun authenticate(reason: String, onResult: (Boolean) -> Unit) {
        val intent = keyguard.createConfirmDeviceCredentialIntent("Nori", reason)
        val launch = launcher
        if (intent == null || launch == null) {
            onResult(true) // nothing to check with: do not lock anyone out
            return
        }
        pending = onResult
        launch.launch(intent)
    }
}
