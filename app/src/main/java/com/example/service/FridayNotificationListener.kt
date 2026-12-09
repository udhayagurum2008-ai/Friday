package com.example.service

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

private const val TAG = "FridayNotifListener"

@AndroidEntryPoint
class FridayNotificationListener : NotificationListenerService() {

    @Inject
    lateinit var bridge: NotificationBridge

    override fun onListenerConnected() {
        super.onListenerConnected()
        Log.i(TAG, "FridayNotificationListener connected")
        bridge.setConnected(true)
        refreshSnapshot()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        Log.i(TAG, "FridayNotificationListener disconnected")
        bridge.setConnected(false)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        refreshSnapshot()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        refreshSnapshot()
    }

    private fun refreshSnapshot() {
        val active = runCatching { activeNotifications?.toList().orEmpty() }.getOrDefault(emptyList())
        val pm = packageManager

        val mapped = active.mapNotNull { sbn ->
            // Ignore Friday's own persistent listener notification and non-clearable system chrome
            if (sbn.packageName == packageName) return@mapNotNull null
            if (sbn.isOngoing) return@mapNotNull null

            val extras = sbn.notification.extras
            val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
            val text = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()
                ?.ifBlank { null }
                ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()

            if (title.isBlank() && text.isBlank()) return@mapNotNull null

            val appLabel = runCatching {
                val appInfo = pm.getApplicationInfo(sbn.packageName, 0)
                pm.getApplicationLabel(appInfo).toString()
            }.getOrDefault(sbn.packageName.substringAfterLast("."))

            var replyAction: Notification.Action? = null
            var remoteInput: android.app.RemoteInput? = null
            sbn.notification.actions?.forEach { action ->
                val ri = action.remoteInputs?.firstOrNull()
                if (ri != null && replyAction == null) {
                    replyAction = action
                    remoteInput = ri
                }
            }

            TrackedNotification(
                id = sbn.key,
                packageName = sbn.packageName,
                appLabel = appLabel,
                title = title.ifBlank { appLabel },
                text = text,
                postTimeMs = sbn.postTime,
                replyAction = replyAction,
                remoteInput = remoteInput
            )
        }.sortedByDescending { it.postTimeMs }

        bridge.updateNotifications(mapped)
    }
}
