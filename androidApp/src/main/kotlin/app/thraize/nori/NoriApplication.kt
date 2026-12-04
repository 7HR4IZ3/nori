package app.thraize.nori

import android.app.Application
import app.thraize.nori.di.androidModule
import app.thraize.nori.data.ProgressStore
import app.thraize.nori.data.downloads.DownloadManager
import app.thraize.nori.di.initNoriKoin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.koin.mp.KoinPlatform

class NoriApplication : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        initNoriKoin(androidModule(this))
        ChapterCheckWorker.ensureChannel(this)
        ChapterCheckWorker.schedule(this)

        // Whenever chapters are queued to save, run as a foreground service so they finish with the app closed.
        val downloads: DownloadManager = KoinPlatform.getKoin().get()
        scope.launch {
            downloads.pending.collect { count -> if (count > 0) DownloadWorker.start(this@NoriApplication) }
        }
        // The "Continue reading" widget follows reading progress.
        val progress: ProgressStore = KoinPlatform.getKoin().get()
        scope.launch { progress.progress.collect { ContinueWidget.refresh(this@NoriApplication) } }
    }
}
