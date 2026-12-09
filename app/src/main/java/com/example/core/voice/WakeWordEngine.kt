package com.example.core.voice

import kotlinx.coroutines.flow.StateFlow

/**
 * Pluggable wake word detection engine.
 * Implemented by [VoskWakeWordEngine] (offline acoustic spotting) and
 * [AndroidSttWakeWordEngine] (on-device continuous STT fallback), and designed so
 * Picovoice Porcupine or another native engine can be dropped in cleanly.
 */
interface WakeWordEngine {
    val engineName: String
    val isRunning: StateFlow<Boolean>
    val amplitude: StateFlow<Float>

    fun isAvailable(): Boolean

    fun start(
        phrases: List<String>,
        sensitivity: Float,
        onWakeDetected: (matchedPhrase: String, trailingCommand: String?) -> Unit,
        onError: (String) -> Unit
    )

    fun stop()
}
