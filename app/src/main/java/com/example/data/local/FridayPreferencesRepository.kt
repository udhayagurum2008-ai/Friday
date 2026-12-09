package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.fridayDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "friday_preferences"
)

enum class WakeEngineMode(val label: String) {
    AUTO("Auto (Vosk if installed, else On-Device STT)"),
    VOSK_OFFLINE("Vosk Offline Keyword Spotting"),
    ANDROID_STT("Android On-Device Speech Wake")
}

enum class AssistantLanguage(val localeTag: String, val label: String, val shortLabel: String) {
    ENGLISH_IN("en-IN", "English (India)", "English"),
    TAMIL("ta-IN", "Tamil (தமிழ்)", "தமிழ்"),
    HINDI("hi-IN", "Hindi (हिन्दी)", "हिन्दी"),
    MIXED_INDIAN("en-IN", "Mixed (Tanglish / Hinglish)", "Mixed")
}

data class FridaySettings(
    val onboardingCompleted: Boolean = false,
    val userName: String = "Boss",
    val wakePhrasesRaw: String = "ok friday, hey friday",
    val wakeWordEnabled: Boolean = true,
    val wakeSensitivity: Float = 0.65f,
    val wakeEngineMode: WakeEngineMode = WakeEngineMode.AUTO,
    val assistantLanguage: AssistantLanguage = AssistantLanguage.ENGLISH_IN,
    val ttsVoiceName: String = "",
    val ttsSpeechRate: Float = 1.05f,
    val ttsPitch: Float = 1.02f,
    val whisperModeEnabled: Boolean = false,
    val voiceMatchEnabled: Boolean = false,
    val voiceProfileSignature: String = "",
    val appAgentEnabled: Boolean = false,
    val localOnlyPrivacyMode: Boolean = false,
    val confirmBeforeCall: Boolean = true,
    val lockScreenRestrictSensitive: Boolean = true,
    val floatingBubbleEnabled: Boolean = false,
    val followUpModeEnabled: Boolean = true,
    val proactiveEnabled: Boolean = true,
    val pauseBelowBatteryPct: Int = 15,
    val activeTimerLabel: String = "",
    val activeTimerEndEpochMs: Long = 0L
) {
    val wakePhrases: List<String>
        get() = wakePhrasesRaw
            .split(",", ";", "\n")
            .map { it.trim().lowercase() }
            .filter { it.isNotBlank() }
            .ifEmpty { listOf("ok friday", "hey friday") }

    val primaryWakePhrase: String
        get() = wakePhrases.firstOrNull()?.replaceFirstChar { it.uppercase() } ?: "Ok Friday"

    val hasVoiceProfile: Boolean
        get() = voiceProfileSignature.isNotBlank()
}

@Singleton
class FridayPreferencesRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private object Keys {
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val USER_NAME = stringPreferencesKey("user_name")
        val WAKE_PHRASES = stringPreferencesKey("wake_phrases")
        val WAKE_WORD_ENABLED = booleanPreferencesKey("wake_word_enabled")
        val WAKE_SENSITIVITY = floatPreferencesKey("wake_sensitivity")
        val WAKE_ENGINE_MODE = stringPreferencesKey("wake_engine_mode")
        val ASSISTANT_LANGUAGE = stringPreferencesKey("assistant_language")
        val TTS_VOICE_NAME = stringPreferencesKey("tts_voice_name")
        val TTS_SPEECH_RATE = floatPreferencesKey("tts_speech_rate")
        val TTS_PITCH = floatPreferencesKey("tts_pitch")
        val WHISPER_MODE_ENABLED = booleanPreferencesKey("whisper_mode_enabled")
        val VOICE_MATCH_ENABLED = booleanPreferencesKey("voice_match_enabled")
        val VOICE_PROFILE_SIGNATURE = stringPreferencesKey("voice_profile_signature")
        val APP_AGENT_ENABLED = booleanPreferencesKey("app_agent_enabled")
        val LOCAL_ONLY_PRIVACY_MODE = booleanPreferencesKey("local_only_privacy_mode")
        val CONFIRM_BEFORE_CALL = booleanPreferencesKey("confirm_before_call")
        val LOCK_SCREEN_RESTRICT_SENSITIVE = booleanPreferencesKey("lock_screen_restrict_sensitive")
        val FLOATING_BUBBLE_ENABLED = booleanPreferencesKey("floating_bubble_enabled")
        val FOLLOW_UP_MODE_ENABLED = booleanPreferencesKey("follow_up_mode_enabled")
        val PROACTIVE_ENABLED = booleanPreferencesKey("proactive_enabled")
        val PAUSE_BELOW_BATTERY = intPreferencesKey("pause_below_battery")
        val ACTIVE_TIMER_LABEL = stringPreferencesKey("active_timer_label")
        val ACTIVE_TIMER_END_MS = longPreferencesKey("active_timer_end_ms")
    }

    val settingsFlow: Flow<FridaySettings> by lazy {
        context.fridayDataStore.data.map { prefs ->
        val modeStr = prefs[Keys.WAKE_ENGINE_MODE] ?: WakeEngineMode.AUTO.name
        val mode = runCatching { WakeEngineMode.valueOf(modeStr) }.getOrDefault(WakeEngineMode.AUTO)
        val langStr = prefs[Keys.ASSISTANT_LANGUAGE] ?: AssistantLanguage.ENGLISH_IN.name
        val language = runCatching { AssistantLanguage.valueOf(langStr) }.getOrDefault(AssistantLanguage.ENGLISH_IN)
        FridaySettings(
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            userName = prefs[Keys.USER_NAME]?.takeIf { it.isNotBlank() } ?: "Boss",
            wakePhrasesRaw = prefs[Keys.WAKE_PHRASES]?.takeIf { it.isNotBlank() }
                ?: "ok friday, hey friday",
            wakeWordEnabled = prefs[Keys.WAKE_WORD_ENABLED] ?: true,
            wakeSensitivity = prefs[Keys.WAKE_SENSITIVITY] ?: 0.65f,
            wakeEngineMode = mode,
            assistantLanguage = language,
            ttsVoiceName = prefs[Keys.TTS_VOICE_NAME] ?: "",
            ttsSpeechRate = prefs[Keys.TTS_SPEECH_RATE] ?: 1.05f,
            ttsPitch = prefs[Keys.TTS_PITCH] ?: 1.02f,
            whisperModeEnabled = prefs[Keys.WHISPER_MODE_ENABLED] ?: false,
            voiceMatchEnabled = prefs[Keys.VOICE_MATCH_ENABLED] ?: false,
            voiceProfileSignature = prefs[Keys.VOICE_PROFILE_SIGNATURE] ?: "",
            appAgentEnabled = prefs[Keys.APP_AGENT_ENABLED] ?: false,
            localOnlyPrivacyMode = prefs[Keys.LOCAL_ONLY_PRIVACY_MODE] ?: false,
            confirmBeforeCall = prefs[Keys.CONFIRM_BEFORE_CALL] ?: true,
            lockScreenRestrictSensitive = prefs[Keys.LOCK_SCREEN_RESTRICT_SENSITIVE] ?: true,
            floatingBubbleEnabled = prefs[Keys.FLOATING_BUBBLE_ENABLED] ?: false,
            followUpModeEnabled = prefs[Keys.FOLLOW_UP_MODE_ENABLED] ?: true,
            proactiveEnabled = prefs[Keys.PROACTIVE_ENABLED] ?: true,
            pauseBelowBatteryPct = prefs[Keys.PAUSE_BELOW_BATTERY] ?: 15,
            activeTimerLabel = prefs[Keys.ACTIVE_TIMER_LABEL] ?: "",
            activeTimerEndEpochMs = prefs[Keys.ACTIVE_TIMER_END_MS] ?: 0L
        )
        }
    }

    suspend fun getCurrentSettings(): FridaySettings = settingsFlow.first()

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.fridayDataStore.edit { it[Keys.ONBOARDING_COMPLETED] = completed }
    }

    suspend fun setUserName(name: String) {
        val cleaned = name.trim().ifBlank { "Boss" }
        context.fridayDataStore.edit { it[Keys.USER_NAME] = cleaned }
    }

    suspend fun setWakePhrases(raw: String) {
        val cleaned = raw.trim().ifBlank { "ok friday, hey friday" }
        context.fridayDataStore.edit { it[Keys.WAKE_PHRASES] = cleaned }
    }

    suspend fun setWakeWordEnabled(enabled: Boolean) {
        context.fridayDataStore.edit { it[Keys.WAKE_WORD_ENABLED] = enabled }
    }

    suspend fun setWakeSensitivity(value: Float) {
        context.fridayDataStore.edit { it[Keys.WAKE_SENSITIVITY] = value.coerceIn(0.2f, 1.0f) }
    }

    suspend fun setWakeEngineMode(mode: WakeEngineMode) {
        context.fridayDataStore.edit { it[Keys.WAKE_ENGINE_MODE] = mode.name }
    }

    suspend fun setAssistantLanguage(language: AssistantLanguage) {
        context.fridayDataStore.edit { it[Keys.ASSISTANT_LANGUAGE] = language.name }
    }

    suspend fun setTtsVoiceName(voiceName: String) {
        context.fridayDataStore.edit { it[Keys.TTS_VOICE_NAME] = voiceName }
    }

    suspend fun setTtsSpeechRate(rate: Float) {
        context.fridayDataStore.edit { it[Keys.TTS_SPEECH_RATE] = rate.coerceIn(0.5f, 2.0f) }
    }

    suspend fun setTtsPitch(pitch: Float) {
        context.fridayDataStore.edit { it[Keys.TTS_PITCH] = pitch.coerceIn(0.5f, 1.8f) }
    }

    suspend fun setWhisperModeEnabled(enabled: Boolean) {
        context.fridayDataStore.edit { it[Keys.WHISPER_MODE_ENABLED] = enabled }
    }

    suspend fun setVoiceMatchEnabled(enabled: Boolean) {
        context.fridayDataStore.edit { it[Keys.VOICE_MATCH_ENABLED] = enabled }
    }

    suspend fun setVoiceProfileSignature(signature: String) {
        context.fridayDataStore.edit { it[Keys.VOICE_PROFILE_SIGNATURE] = signature }
    }

    suspend fun setAppAgentEnabled(enabled: Boolean) {
        context.fridayDataStore.edit { it[Keys.APP_AGENT_ENABLED] = enabled }
    }

    suspend fun setLocalOnlyPrivacyMode(enabled: Boolean) {
        context.fridayDataStore.edit { it[Keys.LOCAL_ONLY_PRIVACY_MODE] = enabled }
    }

    suspend fun setConfirmBeforeCall(confirm: Boolean) {
        context.fridayDataStore.edit { it[Keys.CONFIRM_BEFORE_CALL] = confirm }
    }

    suspend fun setLockScreenRestrictSensitive(restrict: Boolean) {
        context.fridayDataStore.edit { it[Keys.LOCK_SCREEN_RESTRICT_SENSITIVE] = restrict }
    }

    suspend fun setFloatingBubbleEnabled(enabled: Boolean) {
        context.fridayDataStore.edit { it[Keys.FLOATING_BUBBLE_ENABLED] = enabled }
    }

    suspend fun setFollowUpModeEnabled(enabled: Boolean) {
        context.fridayDataStore.edit { it[Keys.FOLLOW_UP_MODE_ENABLED] = enabled }
    }

    suspend fun setProactiveEnabled(enabled: Boolean) {
        context.fridayDataStore.edit { it[Keys.PROACTIVE_ENABLED] = enabled }
    }

    suspend fun setPauseBelowBatteryPct(pct: Int) {
        context.fridayDataStore.edit { it[Keys.PAUSE_BELOW_BATTERY] = pct.coerceIn(0, 50) }
    }

    suspend fun setActiveTimer(label: String, endEpochMs: Long) {
        context.fridayDataStore.edit {
            it[Keys.ACTIVE_TIMER_LABEL] = label
            it[Keys.ACTIVE_TIMER_END_MS] = endEpochMs
        }
    }

    suspend fun clearActiveTimer() {
        context.fridayDataStore.edit {
            it[Keys.ACTIVE_TIMER_LABEL] = ""
            it[Keys.ACTIVE_TIMER_END_MS] = 0L
        }
    }
}
