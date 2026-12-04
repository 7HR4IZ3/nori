package app.thraize.nori

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.thraize.nori.data.downloads.DownloadManager
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.takeWhile
import org.koin.mp.KoinPlatform

/**
 * Keeps saving chapters after you leave the app. While chapters are queued, this runs as a foreground service
 * (with a progress notification) so Android doesn't stop the process; it ends by itself when the queue is empty.
 * The downloads themselves still run in [DownloadManager]; this only keeps the app alive and shows progress.
 */
class DownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val manager = runCatching { KoinPlatform.getKoin().get<DownloadManager>() }.getOrElse { return Result.retry() }
        ensureChannel(applicationContext)
        setForeground(info(manager.pending.value, null))

        var lastShown = 0L
        combine(manager.pending, manager.progress) { pending, progress -> pending to progress }
            .takeWhile { (pending, _) -> pending > 0 }
            .collect { (pending, progress) ->
                val now = System.currentTimeMillis()
                if (now - lastShown >= 1_000) {
                    lastShown = now
                    val active = progress.values.firstOrNull()
                    setForeground(info(pending, active?.let { it.done to it.total }))
                }
            }
        return Result.success()
    }

    private fun info(pending: Int, pages: Pair<Int, Int>?): ForegroundInfo {
        val text = when {
            pending <= 0 -> "Finishing up"
            pending == 1 -> "Saving 1 chapter"
            else -> "Saving $pending chapters"
        }
        val builder = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Nori")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
        if (pages != null && pages.second > 0) builder.setProgress(pages.second, pages.first, false)
        val notification = builder.build()
        return if (Build.VERSION.SDK_INT >= 29) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        private const val CHANNEL = "downloads"
        private const val NOTIFICATION_ID = 7002

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL) != null) return
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Shown while chapters are being saved to this device."
                },
            )
        }

        /** Starts (or keeps) the foreground run; harmless if one is already going. */
        fun start(context: Context) {
            val request = OneTimeWorkRequestBuilder<DownloadWorker>()
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("nori-downloads", ExistingWorkPolicy.KEEP, request)
        }
    }
}
