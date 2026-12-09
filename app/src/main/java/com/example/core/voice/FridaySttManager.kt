package com.example.core.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "FridaySttManager"

@Singleton
class FridaySttManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _partialText = MutableStateFlow("")
    val partialText: StateFlow<String> = _partialText.asStateFlow()

    private val _rmsNormalized = MutableStateFlow(0f)
    val rmsNormalized: StateFlow<Float> = _rmsNormalized.asStateFlow()

    private val _lastTurnWasWhisper = MutableStateFlow(false)
    val lastTurnWasWhisper: StateFlow<Boolean> = _lastTurnWasWhisper.asStateFlow()

    private var peakRmsDuringTurn = 0f
    private var rmsSamplesDuringTurn = 0

    private var onFinalResult: ((String) -> Unit)? = null
    private var onErrorResult: ((Int, String) -> Unit)? = null
    private var deliveredResult = false

    fun isOnDeviceAvailable(): Boolean {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
    }

    fun isStandardAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    fun startListening(
        languageTag: String = "en-IN",
        onResult: (String) -> Unit,
        onError: (Int, String) -> Unit
    ) {
        mainHandler.post {
            stopInternal()
            onFinalResult = onResult
            onErrorResult = onError
            deliveredResult = false
            peakRmsDuringTurn = 0f
            rmsSamplesDuringTurn = 0
            _partialText.value = ""
            _rmsNormalized.value = 0f

            val recognizer = createBestRecognizer()
            if (recognizer == null) {
                _isListening.value = false
                onError(SpeechRecognizer.ERROR_CLIENT, "Speech recognition service is unavailable on this device.")
                return@post
            }
            speechRecognizer = recognizer
            recognizer.setRecognitionListener(createListener())

            val resolvedLang = languageTag.ifBlank { "en-IN" }
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, resolvedLang)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, resolvedLang)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
            }

            try {
                _isListening.value = true
                recognizer.startListening(intent)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start STT", e)
                _isListening.value = false
                onError(SpeechRecognizer.ERROR_CLIENT, e.localizedMessage ?: "Microphone error")
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            stopInternal()
        }
    }

    private fun stopInternal() {
        _isListening.value = false
        _rmsNormalized.value = 0f
        try {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (e: Exception) {
            Log.d(TAG, "Error stopping SpeechRecognizer: ${e.message}")
        }
        speechRecognizer = null
    }

    private fun createBestRecognizer(): SpeechRecognizer? {
        return try {
            if (isOnDeviceAvailable() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            } else if (isStandardAvailable()) {
                SpeechRecognizer.createSpeechRecognizer(context)
            } else {
                null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Falling back to default SpeechRecognizer: ${e.message}")
            runCatching { SpeechRecognizer.createSpeechRecognizer(context) }.getOrNull()
        }
    }

    private fun createListener(): RecognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            _isListening.value = true
        }

        override fun onBeginningOfSpeech() {
            _isListening.value = true
        }

        override fun onRmsChanged(rmsdB: Float) {
            // Typical rmsdB spans -2f..10f; map smoothly into 0f..1f
            val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            _rmsNormalized.value = normalized
            if (normalized > peakRmsDuringTurn) {
                peakRmsDuringTurn = normalized
            }
            rmsSamplesDuringTurn++
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            _rmsNormalized.value = 0f
        }

        override fun onError(error: Int) {
            if (deliveredResult) return
            val partial = _partialText.value.trim()
            stopInternal()
            if (partial.isNotEmpty() && (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)) {
                _lastTurnWasWhisper.value = rmsSamplesDuringTurn >= 4 && peakRmsDuringTurn in 0.01f..0.24f
                deliveredResult = true
                onFinalResult?.invoke(partial)
                return
            }
            deliveredResult = true
            onErrorResult?.invoke(error, errorCodeToMessage(error))
        }

        override fun onResults(results: Bundle?) {
            if (deliveredResult) return
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            val best = matches.firstOrNull()?.trim().orEmpty().ifBlank { _partialText.value.trim() }
            val wasWhisper = rmsSamplesDuringTurn >= 4 && peakRmsDuringTurn in 0.01f..0.24f
            stopInternal()
            deliveredResult = true
            if (best.isNotEmpty()) {
                _lastTurnWasWhisper.value = wasWhisper
                onFinalResult?.invoke(best)
            } else {
                onErrorResult?.invoke(SpeechRecognizer.ERROR_NO_MATCH, "I didn't catch that.")
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            val text = matches.firstOrNull()?.trim().orEmpty()
            if (text.isNotEmpty()) {
                _partialText.value = text
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun errorCodeToMessage(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_AUDIO -> "Audio recording error"
        SpeechRecognizer.ERROR_CLIENT -> "Speech client error"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required"
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech network error (offline pack not installed)"
        SpeechRecognizer.ERROR_NO_MATCH -> "I didn't catch that"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer is busy"
        SpeechRecognizer.ERROR_SERVER -> "Speech service unavailable"
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech heard"
        else -> "Speech recognition error ($code)"
    }
}
