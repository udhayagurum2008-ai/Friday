package com.example.domain.command.impl

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import com.example.domain.command.CommandCategory
import com.example.domain.command.CommandMatch
import com.example.domain.command.CommandResult
import com.example.domain.command.FridayCommand
import com.example.domain.command.ToolDescriptor
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "FindMyPhone"

/**
 * Rings the phone loudly (even when silent/low volume), pulses the camera LED flashlight,
 * and vibrates for up to 15 seconds so the user can locate their misplaced phone hands-free.
 */
@Singleton
class FindMyPhoneCommand @Inject constructor(
    @ApplicationContext private val context: Context,
    private val flashlightCommand: FlashlightCommand
) : FridayCommand {

    private val scope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) }
    private var beaconJob: Job? = null
    private var activeRingtone: Ringtone? = null

    private val _isRinging = MutableStateFlow(false)
    val isRinging: StateFlow<Boolean> = _isRinging.asStateFlow()

    override val id: String = "find_my_phone"
    override val displayName: String = "Find My Phone"
    override val category: CommandCategory = CommandCategory.SYSTEM
    override val priority: Int = 93

    override val keywords: List<String> = listOf(
        "find my phone", "where is my phone", "ring my phone", "stop ringing", "i found my phone"
    )

    override val examplePhrases: List<String> = listOf(
        "Find my phone",
        "Where is my phone?",
        "Stop ringing"
    )

    override val toolDescriptor: ToolDescriptor = ToolDescriptor(
        name = "find_my_phone",
        description = "Ring the phone loudly at alarm volume, flash the torch LED, and vibrate to help locate a misplaced phone."
    )

    override fun parse(normalizedInput: String, rawInput: String): CommandMatch? {
        if (normalizedInput.contains("stop ringing") ||
            normalizedInput.contains("found my phone") ||
            normalizedInput.contains("found it")
        ) {
            if (_isRinging.value) {
                return CommandMatch(this, mapOf("action" to "stop"), 0.96f, "Stop Find My Phone beacon")
            }
        }
        if (normalizedInput.contains("find my phone") ||
            normalizedInput.contains("where is my phone") ||
            normalizedInput.contains("where s my phone") ||
            normalizedInput.contains("wheres my phone") ||
            normalizedInput.contains("ring my phone")
        ) {
            return CommandMatch(this, mapOf("action" to "start"), 0.96f, "Ring & flash phone")
        }
        return null
    }

    override suspend fun execute(params: Map<String, String>, userName: String): CommandResult {
        if (params["action"] == "stop") {
            stopBeacon()
            return CommandResult.Success("Glad you found it, $userName.", commandId = id)
        }

        startBeacon()
        return CommandResult.Success(
            spokenResponse = "I'm right here, $userName! Ringing and flashing your phone now. Say 'stop ringing' once you have it.",
            commandId = id
        )
    }

    fun startBeacon() {
        stopBeacon()
        _isRinging.value = true

        // Boost alarm volume temporarily so it's clearly audible
        runCatching {
            val am = context.getSystemService(AudioManager::class.java)
            if (am != null) {
                val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
                am.setStreamVolume(AudioManager.STREAM_ALARM, (maxVol * 0.85f).toInt().coerceAtLeast(1), 0)
            }
        }

        // Play alarm ringtone
        runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            val ringtone = RingtoneManager.getRingtone(context, uri)
            ringtone?.audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            ringtone?.play()
            activeRingtone = ringtone
        }.onFailure { Log.w(TAG, "Failed playing ringtone: ${it.localizedMessage}") }

        // Pulse flashlight + vibration for 12 seconds
        beaconJob = scope.launch {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Vibrator::class.java)
            }

            repeat(12) { idx ->
                val turnOn = idx % 2 == 0
                if (flashlightCommand.hasFlashHardware()) {
                    flashlightCommand.execute(mapOf("state" to if (turnOn) "on" else "off"), "Boss")
                }
                if (turnOn) {
                    runCatching {
                        vibrator?.vibrate(VibrationEffect.createOneShot(450L, VibrationEffect.DEFAULT_AMPLITUDE))
                    }
                }
                delay(900L)
            }
            stopBeacon()
        }
    }

    fun stopBeacon() {
        beaconJob?.cancel()
        beaconJob = null
        runCatching { activeRingtone?.stop() }
        activeRingtone = null
        _isRinging.value = false
        if (flashlightCommand.isTorchOn.value) {
            scope.launch {
                runCatching { flashlightCommand.execute(mapOf("state" to "off"), "Boss") }
            }
        }
    }
}
