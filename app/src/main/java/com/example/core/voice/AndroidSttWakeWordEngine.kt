package com.example.core.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.domain.command.FuzzyMatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "AndroidSttWakeEngine"

/**
 * Built-in on-device wake word engine powered by Android's on-device SpeechRecognizer.
 * Used automatically whenever a Vosk acoustic model hasn't been installed yet so
 * "Ok Friday" / "Hey Friday" works immediately out of the box.
 */
@Singleton
class AndroidSttWakeWordEngine @Inject constructor(
    @ApplicationContext private val context: Context
) : WakeWordEngine {

    override val engineName: String = "Android On-Device STT"

    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var activePhrases: List<String> = listOf("ok friday", "hey friday")
    private var activeSensitivity: Float = 0.65f
    private var onWakeCallback: ((String, String?) -> Unit)? = null
    private var onErrorCallback: ((String) -> Unit)? = null
    private var restartRunnable: Runnable? = null

    private val _isRunning = MutableStateFlow(false)
    override val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _amplitude = MutableStateFlow(0f)
    override val amplitude: StateFlow<Float> = _amplitude.asStateFlow()

    override fun isAvailable(): Boolean {
        return (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) ||
            SpeechRecognizer.isRecognitionAvailable(context)
    }

    override fun start(
        phrases: List<String>,
        sensitivity: Float,
        onWakeDetected: (matchedPhrase: String, trailingCommand: String?) -> Unit,
        onError: (String) -> Unit
    ) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            onError("Microphone permission is required")
            return
        }
        mainHandler.post {
            stopInternal()
            activePhrases = phrases.map { it.trim().lowercase() }.filter { it.isNotBlank() }
                .ifEmpty { listOf("ok friday", "hey friday") }
            activeSensitivity = sensitivity
            onWakeCallback = onWakeDetected
            onErrorCallback = onError
            _isRunning.value = true
            startCycle()
        }
    }

    override fun stop() {
        mainHandler.post {
            stopInternal()
        }
    }

    private fun stopInternal() {
        _isRunning.value = false
        _amplitude.value = 0f
        restartRunnable?.let { mainHandler.removeCallbacks(it) }
        restartRunnable = null
        try {
            recognizer?.cancel()
            recognizer?.destroy()
        } catch (e: Exception) {
            Log.d(TAG, "Ignoring recognizer cleanup error: ${e.message}")
        }
        recognizer = null
    }

    private fun startCycle() {
        if (!_isRunning.value) return
        try {
            recognizer?.destroy()
            val instance = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
            ) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            } else {
                SpeechRecognizer.createSpeechRecognizer(context)
            }
            recognizer = instance
            instance.setRecognitionListener(createListener())

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            }
            instance.startListening(intent)
        } catch (e: Exception) {
            Log.w(TAG, "Wake cycle failed: ${e.message}")
            scheduleRestart(1500L)
        }
    }

    private fun scheduleRestart(delayMs: Long) {
        if (!_isRunning.value) return
        restartRunnable?.let { mainHandler.removeCallbacks(it) }
        val task = Runnable {
            if (_isRunning.value) startCycle()
        }
        restartRunnable = task
        mainHandler.postDelayed(task, delayMs)
    }

    private fun createListener(): RecognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit

        override fun onRmsChanged(rmsdB: Float) {
            if (_isRunning.value) {
                _amplitude.value = (((rmsdB + 2f) / 14f) * 0.45f).coerceIn(0f, 0.5f)
            }
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() {
            _amplitude.value = 0f
        }

        override fun onError(error: Int) {
            _amplitude.value = 0f
            if (!_isRunning.value) return
            val backoff = when (error) {
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 1400L
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    stopInternal()
                    onErrorCallback?.invoke("Microphone permission required")
                    return
                }
                else -> 450L
            }
            scheduleRestart(backoff)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val candidates = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            // Wait for final if user is mid-sentence with trailing command; trigger immediately if exact bare wake phrase
            for (text in candidates) {
                val match = detectWakePhrase(text)
                if (match != null && match.second.isNullOrBlank()) {
                    triggerWake(match.first, null)
                    return
                }
            }
        }

        override fun onResults(results: Bundle?) {
            val candidates = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            for (text in candidates) {
                val match = detectWakePhrase(text)
                if (match != null) {
                    triggerWake(match.first, match.second)
                    return
                }
            }
            scheduleRestart(350L)
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun triggerWake(matchedPhrase: String, trailingCommand: String?) {
        if (!_isRunning.value) return
        val callback = onWakeCallback
        stopInternal()
        callback?.invoke(matchedPhrase, trailingCommand)
    }

    private fun detectWakePhrase(rawTranscript: String): Pair<String, String?>? {
        val cleaned = rawTranscript.lowercase().replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ").trim()
        if (cleaned.isEmpty()) return null

        val expandedPhrases = buildSet {
            for (p in activePhrases) {
                add(p)
                add(p.replace("ok ", "okay "))
                add(p.replace("okay ", "ok "))
                if (p.contains("friday")) {
                    add(p.replace("friday", "fry day"))
                    add(p.replace("friday", "frieda"))
                }
            }
        }

        for (phrase in expandedPhrases) {
            val idx = cleaned.indexOf(phrase)
            if (idx >= 0) {
                val after = cleaned.substring(idx + phrase.length).trim().ifBlank { null }
                return phrase to after
            }
        }

        // Fuzzy tolerance controlled by user's sensitivity slider (higher sensitivity = lower threshold)
        val threshold = (0.90f - (activeSensitivity * 0.22f)).coerceIn(0.68f, 0.88f)
        val words = cleaned.split(" ")
        if (words.size >= 2) {
            val firstTwo = "${words[0]} ${words[1]}"
            for (phrase in activePhrases) {
                if (FuzzyMatcher.similarity(firstTwo, phrase) >= threshold) {
                    val trailing = words.drop(2).joinToString(" ").ifBlank { null }
                    return phrase to trailing
                }
            }
        }
        return null
    }
}
