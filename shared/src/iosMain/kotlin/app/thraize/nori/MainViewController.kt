package app.thraize.nori

import androidx.compose.ui.window.ComposeUIViewController
import app.thraize.nori.data.MangaRepository
import app.thraize.nori.data.Settings
import app.thraize.nori.data.remote.MangaDexApi
import app.thraize.nori.core.util.startQuickActionBridge
import app.thraize.nori.core.util.startLifecycleBridge
import app.thraize.nori.core.util.startVolumeKeyBridge
import app.thraize.nori.di.initNoriKoin
import app.thraize.nori.di.iosModule
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import org.koin.mp.KoinPlatform
import platform.Foundation.NSProcessInfo

@Suppress("FunctionName")
fun MainViewController() = ComposeUIViewController(
    configure = {
        initNoriKoin(iosModule())
        startQuickActionBridge()
        startVolumeKeyBridge()
        startLifecycleBridge()
        runSelfCheckIfRequested()
    },
) { App() }

/**
 * Diagnostics for device builds: launch with `NORI_SELFCHECK=<mangaId>` and the chapter lookup for that
 * title runs at startup, printing what came back (or the exact error) to the console.
 */
private fun runSelfCheckIfRequested() {
    val mangaId = NSProcessInfo.processInfo.environment["NORI_SELFCHECK"] as? String ?: return
    MainScope().launch {
        val koin = KoinPlatform.getKoin()
        val settings = koin.get<Settings>().current
        println("NORI_SELFCHECK settings languages=${settings.languages} mature=${settings.matureEnabled}")
        try {
            val raw = koin.get<MangaDexApi>().mangaFeed(mangaId, 0, settings.languages, listOf("safe", "suggestive"))
            println("NORI_SELFCHECK raw feed total=${raw.total} returned=${raw.data.size} pages=${raw.data.take(3).map { it.attributes.pages }}")
        } catch (e: Throwable) {
            println("NORI_SELFCHECK raw feed FAILED: $e")
            e.printStackTrace()
        }
        try {
            val chapters = koin.get<MangaRepository>().chapters(mangaId)
            println("NORI_SELFCHECK repository chapters=${chapters.size} first=${chapters.firstOrNull()}")
        } catch (e: Throwable) {
            println("NORI_SELFCHECK repository FAILED: $e")
            e.printStackTrace()
        }
    }
}
