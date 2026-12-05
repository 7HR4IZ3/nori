package app.thraize.nori

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.thraize.nori.data.LibraryStore
import app.thraize.nori.data.MangaRepository
import app.thraize.nori.data.Settings
import app.thraize.nori.data.downloads.DownloadManager
import app.thraize.nori.domain.Chapter
import app.thraize.nori.domain.source
import org.koin.mp.KoinPlatform
import java.util.concurrent.TimeUnit

/**
 * Android's background chapter check: WorkManager wakes the app every few hours, compares the
 * library's newest chapters against a local watermark, and posts one notification per fresh chapter.
 * The iOS side does the same with a BGAppRefreshTask in Platform.swift.
 */
class ChapterCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val koin = runCatching { KoinPlatform.getKoin() }.getOrElse { return Result.retry() }
        val repository = runCatching { koin.get<MangaRepository>() }.getOrElse { return Result.retry() }
        val library = koin.get<LibraryStore>()
        val downloads = koin.get<DownloadManager>()
        val settings = koin.get<Settings>()

        // Muted sources (You > Sources) never notify.
        val muted = settings.current.mutedSources
        val shelf = (library.items.value + downloads.saved.value.values.map { it.manga })
            .distinctBy { it.id }
            .filter { it.source.name !in muted && it.id !in settings.current.mutedTitles }
        if (shelf.isEmpty()) return Result.success()

        val chapters = try {
            repository.recentChapters(shelf.map { it.id })
        } catch (_: Exception) {
            return Result.retry()
        }

        val prefs = applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val watermark = prefs.getString(KEY_WATERMARK, null) ?: settings.current.updatesSeenAt
        // First ever check: just remember where the shelf stands. Notifying for the backlog would
        // announce chapters that were already there when the app was installed.
        if (watermark == null) {
            chapters.mapNotNull { it.publishedAt }.maxOrNull()?.let { newest ->
                prefs.edit().putString(KEY_WATERMARK, newest).apply()
            }
            return Result.success()
        }
        val fresh = chapters
            .mapNotNull { chapter ->
                val published = chapter.publishedAt ?: return@mapNotNull null
                if (published <= watermark) return@mapNotNull null
                chapter
            }
            .distinctBy { Triple(it.mangaId, it.volume, it.number) }
        if (fresh.isEmpty()) return Result.success()

        fresh.mapNotNull { it.publishedAt }.maxOrNull()?.let { newest ->
            prefs.edit().putString(KEY_WATERMARK, newest).apply()
        }

        // One notification per series, however many chapters it got ("3 new chapters · Ch. 5-7"), bundled under
        // a single summary so a busy day is one tidy stack instead of a pile.
        val titles = shelf.associate { it.id to it.title }
        val bySeries = fresh.groupBy { it.mangaId }.entries
            .sortedByDescending { (_, list) -> list.maxOf { it.publishedAt.orEmpty() } }
            .take(MAX_SERIES)
        bySeries.forEach { (mangaId, list) -> notifySeries(titles[mangaId] ?: "New chapters", list) }
        if (bySeries.size > 1) notifySummary(bySeries.map { titles[it.key] ?: "New chapters" })
        return Result.success()
    }

    private fun canNotify(): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(applicationContext, android.Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return NotificationManagerCompat.from(applicationContext).areNotificationsEnabled()
    }

    private fun notifySeries(title: String, chapters: List<Chapter>) {
        if (!canNotify()) return
        val newest = chapters.maxBy { it.publishedAt.orEmpty() }
        val intent = Intent(applicationContext, MainActivity::class.java).apply {
            action = NoriIntents.READ
            putExtra(NoriIntents.MANGA, newest.mangaId)
            putExtra(NoriIntents.CHAPTER, newest.id)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = PendingIntent.getActivity(
            applicationContext,
            newest.mangaId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val numbers = chapters.mapNotNull { it.number?.toDoubleOrNull() }.sorted()
        val body = when {
            chapters.size == 1 -> buildString {
                append(if (newest.number != null) "${newest.label} is out" else "A new chapter is out")
                newest.title?.takeIf { it.isNotBlank() }?.let { append(" · ").append(it) }
            }
            numbers.size >= 2 -> "${chapters.size} new chapters · Ch. ${numbers.first().clean()}-${numbers.last().clean()}"
            else -> "${chapters.size} new chapters"
        }
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setGroup(GROUP)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        NotificationManagerCompat.from(applicationContext).notify(newest.mangaId.hashCode(), notification)
    }

    private fun notifySummary(titles: List<String>) {
        if (!canNotify()) return
        val style = NotificationCompat.InboxStyle().also { s -> titles.forEach { s.addLine(it) } }
        val summary = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("New chapters")
            .setContentText("${titles.size} series have new chapters")
            .setStyle(style)
            .setGroup(GROUP)
            .setGroupSummary(true)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(applicationContext).notify(SUMMARY_ID, summary)
    }

    private fun Double.clean(): String = if (this % 1.0 == 0.0) toLong().toString() else toString()

    @Suppress("unused")
    private fun notify(title: String, chapter: Chapter) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(applicationContext, android.Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        if (!NotificationManagerCompat.from(applicationContext).areNotificationsEnabled()) return

        val intent = Intent(applicationContext, MainActivity::class.java).apply {
            action = NoriIntents.READ
            putExtra(NoriIntents.MANGA, chapter.mangaId)
            putExtra(NoriIntents.CHAPTER, chapter.id)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = PendingIntent.getActivity(
            applicationContext,
            chapter.id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val body = buildString {
            append(if (chapter.number != null) "${chapter.label} is out" else "A new chapter is out")
            chapter.title?.takeIf { it.isNotBlank() }?.let { append(" · ").append(it) }
        }

        val notification = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        NotificationManagerCompat.from(applicationContext).notify(chapter.id.hashCode(), notification)
    }

    companion object {
        private const val CHANNEL = "chapters"
        private const val GROUP = "nori-chapters"
        private const val SUMMARY_ID = 7001
        private const val MAX_SERIES = 6
        private const val PREFS = "nori"
        private const val KEY_WATERMARK = "notifiedAt"

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL) != null) return
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "New chapters", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "A chapter you follow has a new release."
                },
            )
        }

        /** One periodic check, kept across launches so it never multiplies. */
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<ChapterCheckWorker>(4, TimeUnit.HOURS)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork("nori-chapter-check", ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
