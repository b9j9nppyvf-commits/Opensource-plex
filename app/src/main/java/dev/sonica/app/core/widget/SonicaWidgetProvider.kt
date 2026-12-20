package dev.sonica.app.core.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import dev.sonica.app.MainActivity
import dev.sonica.app.R
import dev.sonica.app.core.audio.SonicaMediaLibraryService

class SonicaWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_PLAY_PAUSE = "dev.sonica.app.WIDGET_PLAY_PAUSE"
        const val ACTION_NEXT = "dev.sonica.app.WIDGET_NEXT"
        const val ACTION_PREV = "dev.sonica.app.WIDGET_PREV"

        fun updateAllWidgets(
            context: Context,
            title: String,
            artist: String,
            isPlaying: Boolean
        ) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, SonicaWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isEmpty()) return

            for (id in ids) {
                val views = buildViews(context, title, artist, isPlaying)
                manager.updateAppWidget(id, views)
            }
        }

        private fun buildViews(
            context: Context,
            title: String,
            artist: String,
            isPlaying: Boolean
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_sonica)
            views.setTextViewText(R.id.widget_title, title.ifBlank { "Sonica" })
            views.setTextViewText(R.id.widget_artist, artist.ifBlank { "Tap to open music" })
            views.setTextViewText(R.id.widget_play_pause, if (isPlaying) "❚❚" else "▶")

            val openAppIntent = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            views.setOnClickPendingIntent(R.id.widget_root, openAppIntent)

            views.setOnClickPendingIntent(R.id.widget_prev, widgetActionIntent(context, ACTION_PREV, 1))
            views.setOnClickPendingIntent(R.id.widget_play_pause, widgetActionIntent(context, ACTION_PLAY_PAUSE, 2))
            views.setOnClickPendingIntent(R.id.widget_next, widgetActionIntent(context, ACTION_NEXT, 3))
            return views
        }

        private fun widgetActionIntent(context: Context, action: String, reqCode: Int): PendingIntent {
            val intent = Intent(context, SonicaWidgetProvider::class.java).apply { this.action = action }
            return PendingIntent.getBroadcast(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateAllWidgets(context, "Sonica", "Ready to play", false)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action ?: return
        if (action == ACTION_PLAY_PAUSE || action == ACTION_NEXT || action == ACTION_PREV) {
            val serviceIntent = Intent(context, SonicaMediaLibraryService::class.java).apply {
                this.action = action
            }
            runCatching { context.startService(serviceIntent) }
        }
    }
}
