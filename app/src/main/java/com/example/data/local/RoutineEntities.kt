package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class RoutineTriggerType(val label: String) {
    VOICE("Voice Phrase"),
    CHARGING("Charger Connected"),
    HEADPHONES("Headphones Connected"),
    LOW_BATTERY("Low Battery (<20%)")
}

@Entity(tableName = "routines")
data class RoutineEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val triggerPhrase: String,
    val triggerType: String = RoutineTriggerType.VOICE.name,
    /** Newline-separated commands executed sequentially when this routine runs. */
    val stepsRaw: String,
    val enabled: Boolean = true,
    val createdAtMs: Long = System.currentTimeMillis()
) {
    val steps: List<String>
        get() = stepsRaw.split("\n", ";")
            .map { it.trim() }
            .filter { it.isNotBlank() }
}

@Entity(tableName = "voice_shortcuts")
data class VoiceShortcutEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val spokenPhrase: String,
    val mappedCommand: String,
    val createdAtMs: Long = System.currentTimeMillis()
)
