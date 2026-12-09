package com.example.service

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.FridayApplication
import com.example.MainActivity
import com.example.R
import com.example.core.voice.FridayRuntimeController
import com.example.data.local.FridayPreferencesRepository
import com.example.data.local.RoutineTriggerType
import com.example.data.repository.FridayRoutineRepository
import com.example.domain.command.impl.RoutineCommand
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val TAG = "FridayListenerService"
private const val NOTIFICATION_ID = 4101

@AndroidEntryPoint
class FridayListenerService : Service() {

    @Inject
    lateinit var runtimeController: FridayRuntimeController

    @Inject
    lateinit var preferencesRepository: FridayPreferencesRepository

    @Inject
    lateinit var routineRepository: FridayRoutineRepository

    @Inject
    lateinit var routineCommand: RoutineCommand

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var isPaused = false
    private var triggersRegistered = false

    private val proactiveReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            val triggerType = when (action) {
                Intent.ACTION_POWER_CONNECTED -> RoutineTriggerType.CHARGING
                Intent.ACTION_HEADSET_PLUG -> {
                    if (intent.getIntExtra("state", 0) == 1) RoutineTriggerType.HEADPHONES else return
                }
                Intent.ACTION_BATTERY_LOW -> RoutineTriggerType.LOW_BATTERY
                else -> return
            }
            serviceScope.launch {
                val settings = preferencesRepository.getCurrentSettings()
                if (!settings.proactiveEnabled) return@launch
                val matching = routineRepository.getRoutinesByTrigger(triggerType)
                if (matching.isNotEmpty()) {
                    matching.forEach { routine ->
                        val res = routineCommand.executeRoutineEntity(routine, settings.userName)
                        if (res is com.example.domain.command.CommandResult.Success) {
                            runtimeController.testVoice(res.spokenResponse)
                        }
                    }
                } else if (triggerType == RoutineTriggerType.LOW_BATTERY) {
                    runtimeController.testVoice("Heads up ${settings.userName}, your battery is getting low. Plug in when you can.")
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        registerProactiveTriggers()
        serviceScope.launch {
            routineRepository.ensureStarterRoutines()
            if (preferencesRepository.getCurrentSettings().proactiveEnabled) {
                ProactiveBriefingWorker.schedule(applicationContext)
            }
        }
    }

    private fun registerProactiveTriggers() {
        if (triggersRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_HEADSET_PLUG)
            addAction(Intent.ACTION_BATTERY_LOW)
        }
        runCatching {
            ContextCompat.registerReceiver(this, proactiveReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            triggersRegistered = true
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Android 14+ requires RECORD_AUDIO before starting microphone foreground service
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "Cannot start FridayListenerService without RECORD_AUDIO permission")
            stopSelf()
            return START_NOT_STICKY
        }

        when (intent?.action) {
            ACTION_STOP -> {
                runtimeController.onServiceStopped()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_PAUSE -> {
                isPaused = true
                promoteToForeground(paused = true)
                runtimeController.onServiceStopped()
                return START_STICKY
            }

            ACTION_RESUME -> {
                isPaused = false
                promoteToForeground(paused = false)
                runtimeController.onServiceStarted()
                return START_STICKY
            }

            ACTION_SPEAK_NOW -> {
                isPaused = false
                promoteToForeground(paused = false)
                runtimeController.onServiceStarted()
                runtimeController.startManualListening()
                return START_STICKY
            }

            else -> {
                isPaused = false
                promoteToForeground(paused = false)
                runtimeController.onServiceStarted()
                return START_STICKY
            }
        }
    }

    private fun promoteToForeground(paused: Boolean) {
        serviceScope.launch {
            val wakePhrase = preferencesRepository.getCurrentSettings().primaryWakePhrase
            val notification = buildNotification(wakePhrase, paused)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                    )
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start foreground microphone service", e)
                stopSelf()
            }
        }
    }

    private fun buildNotification(wakePhrase: String, paused: Boolean): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val speakPending = PendingIntent.getService(
            this,
            1,
            Intent(this, FridayListenerService::class.java).setAction(ACTION_SPEAK_NOW),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleAction = if (paused) ACTION_RESUME else ACTION_PAUSE
        val toggleLabel = getString(if (paused) R.string.action_resume_listening else R.string.action_pause_listening)
        val togglePending = PendingIntent.getService(
            this,
            2,
            Intent(this, FridayListenerService::class.java).setAction(toggleAction),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = getString(
            if (paused) R.string.notification_paused_title else R.string.notification_listening_title
        )
        val body = if (paused) {
            getString(R.string.notification_paused_body)
        } else {
            getString(R.string.notification_listening_body, wakePhrase)
        }

        return NotificationCompat.Builder(this, FridayApplication.CHANNEL_LISTENER_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(title)
            .setContentText(body)
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPending)
            .addAction(0, getString(R.string.action_speak_now), speakPending)
            .addAction(0, toggleLabel, togglePending)
            .build()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        ServiceWatchdogWorker.schedule(applicationContext)
    }

    override fun onDestroy() {
        if (triggersRegistered) {
            runCatching { unregisterReceiver(proactiveReceiver) }
            triggersRegistered = false
        }
        runtimeController.onServiceStopped()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.example.friday.ACTION_START"
        const val ACTION_STOP = "com.example.friday.ACTION_STOP"
        const val ACTION_PAUSE = "com.example.friday.ACTION_PAUSE"
        const val ACTION_RESUME = "com.example.friday.ACTION_RESUME"
        const val ACTION_SPEAK_NOW = "com.example.friday.ACTION_SPEAK_NOW"

        fun start(context: Context): Boolean {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                return false
            }
            val intent = Intent(context, FridayListenerService::class.java).setAction(ACTION_START)
            return try {
                ContextCompat.startForegroundService(context, intent)
                true
            } catch (e: Exception) {
                Log.w(TAG, "Could not start foreground service: ${e.message}")
                false
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, FridayListenerService::class.java).setAction(ACTION_STOP)
            runCatching { context.startService(intent) }
        }
    }
}
