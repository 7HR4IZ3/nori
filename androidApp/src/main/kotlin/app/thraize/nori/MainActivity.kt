package app.thraize.nori

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import android.view.KeyEvent
import app.thraize.nori.core.files.AndroidPlatformFiles
import app.thraize.nori.core.files.PlatformFiles
import app.thraize.nori.core.ui.ActivityHolder
import app.thraize.nori.core.ui.AndroidBiometrics
import app.thraize.nori.core.ui.Biometrics
import app.thraize.nori.core.util.AppLifecycle
import org.koin.mp.KoinPlatform
import app.thraize.nori.core.util.QuickAction
import app.thraize.nori.core.util.ReaderKeys
import app.thraize.nori.core.util.QuickActions

/** Intent contract shared with home-screen shortcuts and chapter notifications. */
object NoriIntents {
    const val UPDATES = "app.thraize.nori.quick.updates"
    const val CONTINUE = "app.thraize.nori.quick.continue"
    const val SURPRISE = "app.thraize.nori.quick.surprise"
    const val READ = "app.thraize.nori.quick.read"
    const val MANGA = "mangaId"
    const val CHAPTER = "chapterId"
}

class MainActivity : ComponentActivity() {

    private val askNotifications =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Pastel/light app: always dark system-bar icons, regardless of the device theme.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        ActivityHolder.activity = this
        // Pickers and the credential prompt are launchers that must be registered while the activity starts.
        val koin = KoinPlatform.getKoin()
        (koin.get<PlatformFiles>() as? AndroidPlatformFiles)?.attach(this)
        (koin.get<Biometrics>() as? AndroidBiometrics)?.attach(this)
        ReaderKeys.supported = true
        // A restored activity (after the process was killed) still holds the original intent: don't replay it.
        if (savedInstanceState == null) handleQuickAction(intent)
        setContent { App() }
        maybeAskForNotifications()
    }

    override fun onStart() {
        super.onStart()
        AppLifecycle.inForeground.value = true
    }

    override fun onStop() {
        AppLifecycle.inForeground.value = false
        super.onStop()
    }

    override fun onDestroy() {
        if (ActivityHolder.activity === this) ActivityHolder.activity = null
        super.onDestroy()
    }

    /** Volume keys turn pages while the reader is open and the setting is on; everywhere else they change the volume. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if ((keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) &&
            ReaderKeys.onVolumeKey(volumeUp = keyCode == KeyEvent.KEYCODE_VOLUME_UP)
        ) {
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if ((keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) && ReaderKeys.capturing) return true
        return super.onKeyUp(keyCode, event)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleQuickAction(intent)
    }

    private fun handleQuickAction(intent: Intent?) {
        when (intent?.action) {
            NoriIntents.UPDATES -> QuickActions.offer(QuickAction(QuickAction.Kind.Updates))
            NoriIntents.CONTINUE -> QuickActions.offer(QuickAction(QuickAction.Kind.Continue))
            NoriIntents.SURPRISE -> QuickActions.offer(QuickAction(QuickAction.Kind.Surprise))
            NoriIntents.READ -> {
                val mangaId = intent.getStringExtra(NoriIntents.MANGA)
                val chapterId = intent.getStringExtra(NoriIntents.CHAPTER)
                if (mangaId != null && chapterId != null) {
                    QuickActions.offer(QuickAction(QuickAction.Kind.Read, mangaId, chapterId))
                }
            }
        }
        // Don't replay the same action when the activity is recreated.
        intent?.action = null
    }

    /** Ask once for notification permission (Android 13+); the system handles later denials. */
    private fun maybeAskForNotifications() {
        if (Build.VERSION.SDK_INT < 33) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        val prefs = getSharedPreferences("nori", MODE_PRIVATE)
        if (prefs.getBoolean("askedNotifications", false)) return
        prefs.edit().putBoolean("askedNotifications", true).apply()
        askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}
