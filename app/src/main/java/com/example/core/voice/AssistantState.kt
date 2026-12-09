package com.example.core.voice

enum class FridayState(val displayLabel: String) {
    IDLE("Tap orb or start listener"),
    STANDBY_WAKE("Listening for wake word"),
    LISTENING_COMMAND("Listening to you…"),
    PROCESSING("Processing…"),
    SPEAKING("Speaking…"),
    AWAITING_CONFIRMATION("Say Yes or No"),
    PAUSED_LOW_BATTERY("Paused — low battery"),
    PAUSED_IN_CALL("Paused — active call"),
    PAUSED_MIC_BUSY("Paused — mic in use"),
    ERROR("Attention needed")
}

data class WakeEngineStatus(
    val activeEngineName: String = "Standby",
    val voskModelInstalled: Boolean = false,
    val voskModelPath: String = "",
    val isListening: Boolean = false,
    val pauseReason: String? = null
)

data class PendingConfirmationUi(
    val id: Long,
    val title: String,
    val detail: String,
    val confirmLabel: String = "Yes, do it",
    val cancelLabel: String = "Cancel"
)

data class TtsVoiceOption(
    val name: String,
    val displayLabel: String,
    val localeTag: String,
    val isIndianEnglish: Boolean
)
