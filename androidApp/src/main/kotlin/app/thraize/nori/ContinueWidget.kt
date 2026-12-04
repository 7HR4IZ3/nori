package app.thraize.nori

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import app.thraize.nori.data.LibraryStore
import app.thraize.nori.data.ProgressStore
import app.thraize.nori.data.RecentStore
import app.thraize.nori.data.downloads.DownloadManager
import org.koin.mp.KoinPlatform

/** A home-screen widget showing the story you were last reading; tapping it opens that chapter. */
class ContinueWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { id -> manager.updateAppWidget(id, views(context)) }
    }

    companion object {
        /** Redraws every placed widget; called whenever reading progress changes. */
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, ContinueWidget::class.java))
            if (ids.isEmpty()) return
            ids.forEach { manager.updateAppWidget(it, views(context)) }
        }

        private fun views(context: Context): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_continue)
            val koin = runCatching { KoinPlatform.getKoin() }.getOrNull()
            val progress = koin?.get<ProgressStore>()?.progress?.value.orEmpty()
            val last = progress.entries.maxByOrNull { it.value.sequence }

            val intent = if (last != null) {
                // The title's name: from the library, saved chapters or recently viewed, whichever knows it.
                val known = koin?.let {
                    (it.get<LibraryStore>().items.value +
                        it.get<DownloadManager>().saved.value.values.map { s -> s.manga } +
                        it.get<RecentStore>().items.value).firstOrNull { m -> m.id == last.key }
                }
                views.setTextViewText(R.id.widget_title, known?.title ?: "Your last read")
                views.setTextViewText(R.id.widget_chapter, last.value.lastChapterLabel)
                Intent(context, MainActivity::class.java).apply {
                    action = NoriIntents.READ
                    putExtra(NoriIntents.MANGA, last.key)
                    putExtra(NoriIntents.CHAPTER, last.value.lastChapterId)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
            } else {
                views.setTextViewText(R.id.widget_title, context.getString(R.string.widget_continue_empty))
                views.setTextViewText(R.id.widget_chapter, "")
                Intent(context, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }
            }
            val pending = PendingIntent.getActivity(
                context, 4001, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_root, pending)
            return views
        }
    }
}
