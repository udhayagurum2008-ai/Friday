package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R

/**
 * Futuristic obsidian & cyan Home-Screen Widget that wakes Friday immediately with one tap.
 */
class FridayAppWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            val views = RemoteViews(context.packageName, R.layout.widget_friday_orb)
            val wakeIntent = Intent(context, MainActivity::class.java).apply {
                action = MainActivity.ACTION_WAKE_FRIDAY
                putExtra(MainActivity.EXTRA_AUTO_LISTEN, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                appWidgetId,
                wakeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, pendingIntent)
            views.setOnClickPendingIntent(R.id.widget_speak_btn, pendingIntent)
            views.setOnClickPendingIntent(R.id.widget_orb_icon, pendingIntent)
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
