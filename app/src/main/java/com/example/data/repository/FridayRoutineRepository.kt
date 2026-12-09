package com.example.data.repository

import com.example.data.local.FridayDao
import com.example.data.local.RoutineEntity
import com.example.data.local.RoutineTriggerType
import com.example.data.local.VoiceShortcutEntity
import com.example.domain.command.FuzzyMatcher
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FridayRoutineRepository @Inject constructor(
    private val dao: FridayDao
) {
    val allRoutines: Flow<List<RoutineEntity>> = dao.observeAllRoutines()
    val allShortcuts: Flow<List<VoiceShortcutEntity>> = dao.observeAllShortcuts()

    suspend fun ensureStarterRoutines() {
        if (dao.getAllRoutines().isNotEmpty()) return
        val starters = listOf(
            RoutineEntity(
                name = "Good Morning",
                triggerPhrase = "good morning",
                triggerType = RoutineTriggerType.VOICE.name,
                stepsRaw = "what time is it\nwhat is the weather\nwhat's my day"
            ),
            RoutineEntity(
                name = "Study Mode",
                triggerPhrase = "study mode",
                triggerType = RoutineTriggerType.VOICE.name,
                stepsRaw = "turn on do not disturb\nset volume to 35%\nset a timer for 25 minutes for study pomodoro"
            ),
            RoutineEntity(
                name = "Sleep Mode",
                triggerPhrase = "sleep mode",
                triggerType = RoutineTriggerType.VOICE.name,
                stepsRaw = "turn off flashlight\nturn on do not disturb\nset brightness to 15%"
            ),
            RoutineEntity(
                name = "Driving Mode",
                triggerPhrase = "driving mode",
                triggerType = RoutineTriggerType.VOICE.name,
                stepsRaw = "set volume to 80%\nplay lofi beats on spotify\nread my notifications"
            )
        )
        starters.forEach { dao.upsertRoutine(it) }
    }

    suspend fun findRoutineByNameOrPhrase(query: String): RoutineEntity? {
        ensureStarterRoutines()
        val norm = FuzzyMatcher.normalize(query)
        if (norm.isBlank()) return null
        val routines = dao.getAllRoutines().filter { it.enabled }
        return routines.firstOrNull {
            FuzzyMatcher.normalize(it.name) == norm || FuzzyMatcher.normalize(it.triggerPhrase) == norm
        } ?: routines.maxByOrNull { r ->
            maxOf(
                FuzzyMatcher.similarity(norm, FuzzyMatcher.normalize(r.name)),
                FuzzyMatcher.similarity(norm, FuzzyMatcher.normalize(r.triggerPhrase))
            )
        }?.takeIf { r ->
            maxOf(
                FuzzyMatcher.similarity(norm, FuzzyMatcher.normalize(r.name)),
                FuzzyMatcher.similarity(norm, FuzzyMatcher.normalize(r.triggerPhrase))
            ) >= 0.72f
        }
    }

    suspend fun getRoutinesByTrigger(triggerType: RoutineTriggerType): List<RoutineEntity> {
        ensureStarterRoutines()
        return dao.getAllRoutines().filter { it.enabled && it.triggerType == triggerType.name }
    }

    suspend fun findMatchingShortcut(normalizedInput: String): VoiceShortcutEntity? {
        val shortcuts = dao.getAllShortcuts()
        return shortcuts.firstOrNull { FuzzyMatcher.normalize(it.spokenPhrase) == normalizedInput }
    }

    suspend fun saveRoutine(
        name: String,
        triggerPhrase: String,
        triggerType: RoutineTriggerType,
        stepsRaw: String
    ) {
        dao.upsertRoutine(
            RoutineEntity(
                name = name.trim(),
                triggerPhrase = triggerPhrase.trim().lowercase().ifBlank { name.trim().lowercase() },
                triggerType = triggerType.name,
                stepsRaw = stepsRaw.trim()
            )
        )
    }

    suspend fun setRoutineEnabled(id: Long, enabled: Boolean) = dao.setRoutineEnabled(id, enabled)

    suspend fun deleteRoutine(id: Long) = dao.deleteRoutine(id)

    suspend fun saveShortcut(spokenPhrase: String, mappedCommand: String) {
        dao.upsertShortcut(
            VoiceShortcutEntity(
                spokenPhrase = spokenPhrase.trim().lowercase(),
                mappedCommand = mappedCommand.trim()
            )
        )
    }

    suspend fun deleteShortcut(id: Long) = dao.deleteShortcut(id)
}
