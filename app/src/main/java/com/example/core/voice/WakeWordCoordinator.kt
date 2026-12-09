package com.example.core.voice

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.util.Log
import com.example.data.local.FridaySettings
import com.example.data.local.WakeEngineMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "WakeWordCoordinator"

@Singleton
class WakeWordCoordinator @Inject constructor(
    @ApplicationContext private val context: Context,
    private val voskEngine: VoskWakeWordEngine,
    private val androidSttEngine: AndroidSttWakeWordEngine
) {
    private var activeEngine: WakeWordEngine? = null

    private val _status = MutableStateFlow(
        WakeEngineStatus(
            activeEngineName = resolvePreferredEngineName(WakeEngineMode.AUTO),
            voskModelInstalled = voskEngine.isAvailable(),
            voskModelPath = voskEngine.modelDirectory.absolutePath,
            isListening = false
        )
    )
    val status: StateFlow<WakeEngineStatus> = _status.asStateFlow()

    val voskAmplitude: StateFlow<Float> get() = voskEngine.amplitude
    val sttAmplitude: StateFlow<Float> get() = androidSttEngine.amplitude

    fun refreshModelStatus(mode: WakeEngineMode = WakeEngineMode.AUTO) {
        _status.value = _status.value.copy(
            activeEngineName = resolvePreferredEngineName(mode),
            voskModelInstalled = voskEngine.isAvailable(),
            voskModelPath = voskEngine.modelDirectory.absolutePath
        )
    }

    fun checkEnvironmentPauseReason(settings: FridaySettings): Pair<FridayState, String>? {
        val batteryPct = getBatteryPercentage()
        val isCharging = isDeviceCharging()
        if (!isCharging && settings.pauseBelowBatteryPct > 0 && batteryPct in 1..settings.pauseBelowBatteryPct) {
            return FridayState.PAUSED_LOW_BATTERY to "Battery at $batteryPct% (pause threshold ${settings.pauseBelowBatteryPct}%)"
        }

        val audioManager = context.getSystemService(AudioManager::class.java)
        if (audioManager != null) {
            val mode = audioManager.mode
            if (mode == AudioManager.MODE_IN_CALL ||
                mode == AudioManager.MODE_RINGTONE ||
                mode == AudioManager.MODE_IN_COMMUNICATION
            ) {
                return FridayState.PAUSED_IN_CALL to "Active phone or voice call"
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val activeRecordings = runCatching { audioManager.activeRecordingConfigurations }.getOrDefault(emptyList())
                val otherAppRecording = activeRecordings.any { config ->
                    !config.isClientSilenced && activeEngine?.isRunning?.value != true
                }
                if (otherAppRecording) {
                    return FridayState.PAUSED_MIC_BUSY to "Another app is using the microphone"
                }
            }
        }

        return null
    }

    fun start(
        settings: FridaySettings,
        onWakeDetected: (matchedPhrase: String, trailingCommand: String?) -> Unit,
        onError: (String) -> Unit
    ): Boolean {
        stop()

        val pauseReason = checkEnvironmentPauseReason(settings)
        if (pauseReason != null) {
            _status.value = WakeEngineStatus(
                activeEngineName = resolvePreferredEngineName(settings.wakeEngineMode),
                voskModelInstalled = voskEngine.isAvailable(),
                voskModelPath = voskEngine.modelDirectory.absolutePath,
                isListening = false,
                pauseReason = pauseReason.second
            )
            return false
        }

        val engine = selectEngine(settings.wakeEngineMode)
        if (engine == null) {
            val msg = "No wake word engine available on this device"
            _status.value = _status.value.copy(isListening = false, pauseReason = msg)
            onError(msg)
            return false
        }

        activeEngine = engine
        _status.value = WakeEngineStatus(
            activeEngineName = engine.engineName,
            voskModelInstalled = voskEngine.isAvailable(),
            voskModelPath = voskEngine.modelDirectory.absolutePath,
            isListening = true,
            pauseReason = null
        )

        Log.i(TAG, "Starting wake engine: ${engine.engineName} for phrases=${settings.wakePhrases}")
        engine.start(
            phrases = settings.wakePhrases,
            sensitivity = settings.wakeSensitivity,
            onWakeDetected = { phrase, trailing ->
                _status.value = _status.value.copy(isListening = false)
                onWakeDetected(phrase, trailing)
            },
            onError = { err ->
                _status.value = _status.value.copy(isListening = false, pauseReason = err)
                onError(err)
            }
        )
        return true
    }

    fun stop() {
        activeEngine?.stop()
        activeEngine = null
        _status.value = _status.value.copy(isListening = false)
    }

    private fun selectEngine(mode: WakeEngineMode): WakeWordEngine? = when (mode) {
        WakeEngineMode.VOSK_OFFLINE -> if (voskEngine.isAvailable()) voskEngine else androidSttEngine.takeIf { it.isAvailable() }
        WakeEngineMode.ANDROID_STT -> androidSttEngine.takeIf { it.isAvailable() }
        WakeEngineMode.AUTO -> when {
            voskEngine.isAvailable() -> voskEngine
            androidSttEngine.isAvailable() -> androidSttEngine
            else -> null
        }
    }

    private fun resolvePreferredEngineName(mode: WakeEngineMode): String = when (mode) {
        WakeEngineMode.VOSK_OFFLINE -> if (voskEngine.isAvailable()) voskEngine.engineName else "${androidSttEngine.engineName} (Vosk model not installed)"
        WakeEngineMode.ANDROID_STT -> androidSttEngine.engineName
        WakeEngineMode.AUTO -> if (voskEngine.isAvailable()) voskEngine.engineName else androidSttEngine.engineName
    }

    fun getBatteryPercentage(): Int {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        if (level < 0 || scale <= 0) return 100
        return (level * 100) / scale
    }

    fun isDeviceCharging(): Boolean {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        return status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
    }
}
