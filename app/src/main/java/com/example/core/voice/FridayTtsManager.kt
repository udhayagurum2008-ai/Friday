package com.example.core.voice

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import com.example.data.local.AssistantLanguage
import com.example.data.local.FridayPreferencesRepository
import com.example.data.local.FridaySettings
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "FridayTtsManager"

@Singleton
class FridayTtsManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferencesRepository: FridayPreferencesRepository
) : TextToSpeech.OnInitListener {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var tts: TextToSpeech? = null
    private var latestSettings: FridaySettings = FridaySettings()
    private val completionCallbacks = ConcurrentHashMap<String, () -> Unit>()

    private val _isReady = MutableStateFlow(false)
    val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _availableVoices = MutableStateFlow<List<TtsVoiceOption>>(emptyList())
    val availableVoices: StateFlow<List<TtsVoiceOption>> = _availableVoices.asStateFlow()

    init {
        initializeEngine()
        scope.launch {
            preferencesRepository.settingsFlow.collect { settings ->
                latestSettings = settings
                if (_isReady.value) {
                    applySettings(settings)
                }
            }
        }
    }

    private fun initializeEngine() {
        try {
            tts = TextToSpeech(context, this)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to create TextToSpeech engine", e)
        }
    }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            Log.e(TAG, "TextToSpeech init failed with status=$status")
            _isReady.value = false
            return
        }

        val engine = tts ?: return
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                _isSpeaking.value = true
            }

            override fun onDone(utteranceId: String?) {
                _isSpeaking.value = false
                utteranceId?.let { completionCallbacks.remove(it)?.invoke() }
            }

            @Deprecated("Deprecated in Android API")
            override fun onError(utteranceId: String?) {
                _isSpeaking.value = false
                utteranceId?.let { completionCallbacks.remove(it)?.invoke() }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                _isSpeaking.value = false
                utteranceId?.let { completionCallbacks.remove(it)?.invoke() }
            }

            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                _isSpeaking.value = false
                utteranceId?.let { completionCallbacks.remove(it) }
            }
        })

        loadVoiceList(engine)
        applySettings(latestSettings)
        _isReady.value = true
    }

    private fun loadVoiceList(engine: TextToSpeech) {
        val voices = runCatching { engine.voices?.toList().orEmpty() }.getOrDefault(emptyList())
        val supportedLangs = setOf("en", "ta", "hi")
        val filtered = voices
            .filter { it.locale.language.lowercase() in supportedLangs && !it.isNetworkConnectionRequired }
            .ifEmpty { voices.filter { it.locale.language.lowercase() in supportedLangs } }
            .sortedWith(
                compareByDescending<Voice> { it.locale.country.equals("IN", ignoreCase = true) }
                    .thenBy { it.locale.language }
                    .thenBy { it.name }
            )
            .map { voice ->
                val isIndian = voice.locale.country.equals("IN", ignoreCase = true)
                val friendlyRegion = when (voice.locale.language.lowercase()) {
                    "ta" -> "Tamil (India)"
                    "hi" -> "Hindi (India)"
                    else -> when (voice.locale.country.uppercase()) {
                        "IN" -> "English (India)"
                        "GB" -> "English (UK)"
                        "US" -> "English (US)"
                        "AU" -> "English (AU)"
                        else -> voice.locale.displayName
                    }
                }
                val suffix = voice.name.substringAfterLast("-").take(14)
                TtsVoiceOption(
                    name = voice.name,
                    displayLabel = "$friendlyRegion · $suffix",
                    localeTag = voice.locale.toLanguageTag(),
                    isIndianEnglish = isIndian
                )
            }
        _availableVoices.value = filtered
    }

    private fun applySettings(settings: FridaySettings) {
        val engine = tts ?: return
        val whisper = settings.whisperModeEnabled
        engine.setSpeechRate(if (whisper) (settings.ttsSpeechRate * 0.92f).coerceIn(0.7f, 1.4f) else settings.ttsSpeechRate)
        engine.setPitch(if (whisper) (settings.ttsPitch * 0.88f).coerceIn(0.7f, 1.2f) else settings.ttsPitch)

        val voices = runCatching { engine.voices?.toList().orEmpty() }.getOrDefault(emptyList())
        val selectedVoice = if (settings.ttsVoiceName.isNotBlank()) {
            voices.firstOrNull { it.name == settings.ttsVoiceName }
        } else {
            selectVoiceForLanguage(voices, settings.assistantLanguage)
        }

        if (selectedVoice != null) {
            engine.voice = selectedVoice
        } else {
            val targetLocale = Locale.forLanguageTag(settings.assistantLanguage.localeTag)
            val result = engine.setLanguage(targetLocale)
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                val fallback = engine.setLanguage(Locale.forLanguageTag("en-IN"))
                if (fallback == TextToSpeech.LANG_MISSING_DATA || fallback == TextToSpeech.LANG_NOT_SUPPORTED) {
                    engine.setLanguage(Locale.US)
                }
            }
        }
    }

    private fun selectVoiceForLanguage(voices: List<Voice>, language: AssistantLanguage): Voice? {
        return when (language) {
            AssistantLanguage.TAMIL -> {
                voices.firstOrNull { it.locale.language.equals("ta", ignoreCase = true) && !it.isNetworkConnectionRequired }
                    ?: voices.firstOrNull { it.locale.language.equals("ta", ignoreCase = true) }
                    ?: selectDefaultIndianFemaleVoice(voices)
            }
            AssistantLanguage.HINDI -> {
                voices.firstOrNull { it.locale.language.equals("hi", ignoreCase = true) && !it.isNetworkConnectionRequired }
                    ?: voices.firstOrNull { it.locale.language.equals("hi", ignoreCase = true) }
                    ?: selectDefaultIndianFemaleVoice(voices)
            }
            AssistantLanguage.ENGLISH_IN, AssistantLanguage.MIXED_INDIAN -> {
                selectDefaultIndianFemaleVoice(voices)
            }
        }
    }

    private fun selectDefaultIndianFemaleVoice(voices: List<Voice>): Voice? {
        val indianVoices = voices.filter {
            it.locale.language.equals("en", ignoreCase = true) &&
                it.locale.country.equals("IN", ignoreCase = true)
        }
        // Prefer local offline Indian English female-tagged voices (e.g., Google TTS en-in-x-end/ene/enc)
        return indianVoices.firstOrNull { voice ->
            !voice.isNetworkConnectionRequired && (
                voice.name.contains("female", ignoreCase = true) ||
                    voice.name.contains("end", ignoreCase = true) ||
                    voice.name.contains("enc", ignoreCase = true) ||
                    voice.name.contains("ena", ignoreCase = true)
                )
        } ?: indianVoices.firstOrNull { !it.isNetworkConnectionRequired }
            ?: indianVoices.firstOrNull()
    }

    fun speak(
        text: String,
        whisperOverride: Boolean = false,
        onDone: (() -> Unit)? = null
    ) {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) {
            onDone?.invoke()
            return
        }
        val engine = tts
        if (engine == null || !_isReady.value) {
            onDone?.invoke()
            return
        }

        val useWhisper = latestSettings.whisperModeEnabled || whisperOverride
        engine.setSpeechRate(
            if (useWhisper) (latestSettings.ttsSpeechRate * 0.92f).coerceIn(0.7f, 1.4f) else latestSettings.ttsSpeechRate
        )
        engine.setPitch(
            if (useWhisper) (latestSettings.ttsPitch * 0.88f).coerceIn(0.7f, 1.2f) else latestSettings.ttsPitch
        )

        val utteranceId = UUID.randomUUID().toString()
        if (onDone != null) {
            completionCallbacks[utteranceId] = onDone
        }
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, if (useWhisper) 0.30f else 1.0f)
        }
        val queued = engine.speak(cleanText, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
        if (queued != TextToSpeech.SUCCESS) {
            completionCallbacks.remove(utteranceId)
            _isSpeaking.value = false
            onDone?.invoke()
        }
    }

    fun stop() {
        completionCallbacks.clear()
        runCatching { tts?.stop() }
        _isSpeaking.value = false
    }

    fun shutdown() {
        stop()
        runCatching { tts?.shutdown() }
        tts = null
        _isReady.value = false
    }
}
