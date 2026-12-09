package com.example.service

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "NotificationBridge"

data class TrackedNotification(
    val id: String,
    val packageName: String,
    val appLabel: String,
    val title: String,
    val text: String,
    val postTimeMs: Long,
    val replyAction: Notification.Action?,
    val remoteInput: RemoteInput?
) {
    val canReply: Boolean get() = replyAction != null && remoteInput != null
}

data class NowPlayingInfo(
    val title: String,
    val artist: String,
    val album: String,
    val appName: String,
    val isPlaying: Boolean
)

/**
 * Shared singleton bridge between [FridayNotificationListener] and commands/UI,
 * providing unread notification reading, RemoteInput direct replies, and universal
 * MediaSession playback controls for any active audio/video app.
 */
@Singleton
class NotificationBridge @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _notifications = MutableStateFlow<List<TrackedNotification>>(emptyList())
    val notifications: StateFlow<List<TrackedNotification>> = _notifications.asStateFlow()

    fun setConnected(connected: Boolean) {
        _isConnected.value = connected
    }

    fun updateNotifications(items: List<TrackedNotification>) {
        _notifications.value = items
    }

    fun isNotificationAccessEnabled(): Boolean {
        val enabledListeners = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        ).orEmpty()
        return enabledListeners.contains(context.packageName)
    }

    fun replyToNotification(notificationId: String, replyText: String): Result<String> {
        val target = _notifications.value.firstOrNull {
            it.id == notificationId || it.title.equals(notificationId, ignoreCase = true)
        } ?: _notifications.value.firstOrNull { it.canReply }
            ?: return Result.failure(IllegalStateException("No replyable notification found."))

        val action = target.replyAction
        val remoteInput = target.remoteInput
        if (action == null || remoteInput == null) {
            return Result.failure(IllegalStateException("That notification from ${target.appLabel} doesn't support quick reply."))
        }

        return runCatching {
            val fillInIntent = Intent()
            val bundle = Bundle().apply {
                putCharSequence(remoteInput.resultKey, replyText)
            }
            RemoteInput.addResultsToIntent(arrayOf(remoteInput), fillInIntent, bundle)
            action.actionIntent.send(context, 0, fillInIntent)
            "Replied to ${target.title} on ${target.appLabel}."
        }
    }

    fun getActiveMediaControllers(): List<MediaController> {
        if (!isNotificationAccessEnabled()) return emptyList()
        return runCatching {
            val msm = context.getSystemService(MediaSessionManager::class.java) ?: return emptyList()
            val component = ComponentName(context, FridayNotificationListener::class.java)
            msm.getActiveSessions(component)
        }.getOrDefault(emptyList())
    }

    fun getPrimaryMediaController(): MediaController? {
        val controllers = getActiveMediaControllers()
        return controllers.firstOrNull {
            it.playbackState?.state == PlaybackState.STATE_PLAYING
        } ?: controllers.firstOrNull()
    }

    fun getNowPlaying(): NowPlayingInfo? {
        val controller = getPrimaryMediaController() ?: return null
        val meta = controller.metadata ?: return null
        val title = meta.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty().trim()
        val artist = meta.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: ""
        val album = meta.getString(MediaMetadata.METADATA_KEY_ALBUM).orEmpty().trim()
        if (title.isEmpty() && artist.isEmpty()) return null

        val appName = runCatching {
            val pm = context.packageManager
            val info = pm.getApplicationInfo(controller.packageName, 0)
            pm.getApplicationLabel(info).toString()
        }.getOrDefault(controller.packageName.substringAfterLast("."))

        return NowPlayingInfo(
            title = title.ifBlank { "Unknown track" },
            artist = artist.trim(),
            album = album,
            appName = appName,
            isPlaying = controller.playbackState?.state == PlaybackState.STATE_PLAYING
        )
    }

    fun sendMediaAction(action: String): Result<String> {
        val controller = getPrimaryMediaController()
        if (controller != null) {
            return runCatching {
                val controls = controller.transportControls
                when (action) {
                    "play" -> {
                        controls.play()
                        "Resumed playback."
                    }
                    "pause" -> {
                        controls.pause()
                        "Paused playback."
                    }
                    "next" -> {
                        controls.skipToNext()
                        "Skipped to the next track."
                    }
                    "previous" -> {
                        controls.skipToPrevious()
                        "Going back to the previous track."
                    }
                    "stop" -> {
                        controls.stop()
                        "Stopped playback."
                    }
                    else -> {
                        dispatchFallbackMediaKey(action)
                    }
                }
            }
        }
        return runCatching { dispatchFallbackMediaKey(action) }
    }

    private fun dispatchFallbackMediaKey(action: String): String {
        val am = context.getSystemService(AudioManager::class.java)
            ?: throw IllegalStateException("Audio service unavailable")
        val keyCode = when (action) {
            "play" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "stop" -> KeyEvent.KEYCODE_MEDIA_STOP
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        Log.d(TAG, "Dispatched fallback media key $keyCode for $action")
        return when (action) {
            "play" -> "Sent play command."
            "pause" -> "Paused media."
            "next" -> "Skipped to next track."
            "previous" -> "Returned to previous track."
            else -> "Toggled media playback."
        }
    }
}
