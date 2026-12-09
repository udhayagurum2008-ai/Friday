package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.example.service.ServiceWatchdogWorker
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class FridayApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
        ServiceWatchdogWorker.schedule(this)
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            val listenerChannel = NotificationChannel(
                CHANNEL_LISTENER_ID,
                getString(R.string.notification_channel_listener_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_listener_desc)
                setShowBadge(false)
                enableLights(false)
                enableVibration(false)
            }
            manager.createNotificationChannel(listenerChannel)

            val reminderChannel = NotificationChannel(
                CHANNEL_REMINDER_ID,
                "Friday Reminders",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Time-sensitive voice reminders created with Friday"
                enableVibration(true)
            }
            manager.createNotificationChannel(reminderChannel)
        }
    }

    companion object {
        const val CHANNEL_LISTENER_ID = "friday_listener_channel"
        const val CHANNEL_REMINDER_ID = "friday_reminder_channel"
    }
}
