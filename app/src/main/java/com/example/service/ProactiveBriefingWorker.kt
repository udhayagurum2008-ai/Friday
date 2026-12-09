package com.example.service

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.FridayApplication
import com.example.MainActivity
import java.util.concurrent.TimeUnit

/**
 * Proactive Friday background checker:
 * Periodically inspects the user's Calendar for meetings starting in the next 30 minutes
 * and sends a timely briefing notification with a 1-tap "Brief Me" voice button.
 */
class ProactiveBriefingWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.READ_CALENDAR) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return Result.success()
        }

        val now = System.currentTimeMillis()
        val windowEnd = now + TimeUnit.MINUTES.toMillis(30)

        val upcomingTitle = findNextUpcomingEvent(now, windowEnd)
        if (!upcomingTitle.isNullOrBlank()) {
            postProactiveNotification(upcomingTitle)
        }
        return Result.success()
    }

    private fun findNextUpcomingEvent(startMs: Long, endMs: Long): String? {
        return runCatching {
            val builder = CalendarContract.Instances.CONTENT_URI.buildUpon()
            android.content.ContentUris.appendId(builder, startMs)
            android.content.ContentUris.appendId(builder, endMs)
            val projection = arrayOf(
                CalendarContract.Instances.TITLE,
                CalendarContract.Instances.BEGIN
            )
            applicationContext.contentResolver.query(
                builder.build(),
                projection,
                null,
                null,
                "${CalendarContract.Instances.BEGIN} ASC"
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val title = cursor.getString(0)?.trim().orEmpty()
                    val begin = cursor.getLong(1)
                    val minsAway = ((begin - startMs) / 60_000L).coerceAtLeast(1L)
                    if (title.isNotBlank()) "$title in $minsAway min" else null
                } else null
            }
        }.getOrNull()
    }

    private fun postProactiveNotification(eventSummary: String) {
        val openIntent = Intent(applicationContext, MainActivity::class.java).apply {
            action = MainActivity.ACTION_WAKE_FRIDAY
            putExtra(MainActivity.EXTRA_AUTO_LISTEN, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val pi = PendingIntent.getActivity(
            applicationContext,
            7801,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(applicationContext, FridayApplication.CHANNEL_REMINDER_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Friday Proactive Briefing")
            .setContentText("Coming up: $eventSummary")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .addAction(0, "Brief Me", pi)
            .build()

        runCatching {
            if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            ) {
                NotificationManagerCompat.from(applicationContext).notify(7801, notification)
            }
        }
    }

    companion object {
        private const val WORK_NAME = "friday_proactive_briefing"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<ProactiveBriefingWorker>(30, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }
}
