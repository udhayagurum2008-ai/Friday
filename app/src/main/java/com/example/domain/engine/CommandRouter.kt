package com.example.domain.engine

import com.example.data.local.FridayPreferencesRepository
import com.example.data.repository.FridayRoutineRepository
import com.example.domain.command.CommandMatch
import com.example.domain.command.OfflineCommandParser
import com.example.domain.command.ParsedIntent
import com.example.domain.command.impl.RoutineCommand
import javax.inject.Inject
import javax.inject.Singleton

sealed class RoutedActionPlan {
    data object InterruptSpeech : RoutedActionPlan()
    data object ConfirmPending : RoutedActionPlan()
    data object CancelPending : RoutedActionPlan()
    data class ExecuteSteps(
        val steps: List<CommandMatch>,
        val source: String = "OFFLINE"
    ) : RoutedActionPlan()

    data class AskGemini(
        val input: String,
        val userName: String,
        val isMultiStep: Boolean = false
    ) : RoutedActionPlan()
}

/**
 * Offline-first hybrid command router:
 * 1. Expands user-defined Custom Voice Shortcuts ("when I say X -> do Y").
 * 2. Matches user-defined Routines by custom trigger phrase.
 * 3. Single everyday commands execute immediately on-device via [OfflineCommandParser] (<1s, zero internet).
 * 4. Multi-step chained requests & open-ended knowledge queries route to Gemini function calling.
 */
@Singleton
class CommandRouter @Inject constructor(
    private val offlineParser: OfflineCommandParser,
    private val preferencesRepository: FridayPreferencesRepository,
    private val routineRepository: FridayRoutineRepository,
    private val routineCommand: RoutineCommand
) {
    private val actionVerbs = listOf(
        "open ", "launch ", "play ", "pause ", "resume ", "skip ", "next ",
        "call ", "text ", "message ", "sms ", "whatsapp ", "send ",
        "turn on ", "turn off ", "flashlight", "torch",
        "set volume", "volume ", "mute", "unmute",
        "set alarm", "set a timer", "timer ", "alarm ", "remind me",
        "navigate ", "directions ", "weather", "schedule", "calendar",
        "remember ", "read notifications", "reply ", "brightness", "do not disturb"
    )

    suspend fun route(
        rawInput: String,
        awaitingConfirmation: Boolean
    ): RoutedActionPlan {
        val settings = preferencesRepository.getCurrentSettings()
        var effectiveRaw = rawInput
        var stripped = offlineParser.stripWakePrefix(rawInput, settings.wakePhrases)

        // 1. Expand custom voice shortcuts ("when I say X -> do Y")
        if (!awaitingConfirmation && stripped.isNotBlank()) {
            val shortcut = routineRepository.findMatchingShortcut(stripped)
            if (shortcut != null) {
                effectiveRaw = shortcut.mappedCommand
                stripped = offlineParser.stripWakePrefix(effectiveRaw, settings.wakePhrases)
            }
        }

        // 2. Match custom user routine trigger phrases directly
        if (!awaitingConfirmation && stripped.isNotBlank()) {
            val customRoutine = routineRepository.findRoutineByNameOrPhrase(stripped)
            if (customRoutine != null) {
                return RoutedActionPlan.ExecuteSteps(
                    steps = listOf(
                        CommandMatch(
                            command = routineCommand,
                            params = mapOf("name" to customRoutine.name),
                            confidence = 0.97f,
                            summary = "Routine: ${customRoutine.name}"
                        )
                    ),
                    source = "ROUTINE"
                )
            }
        }

        // 3. Detect multi-step chains before single-step offline regex grabs only the first clause
        if (!awaitingConfirmation && isLikelyMultiStep(stripped)) {
            return RoutedActionPlan.AskGemini(
                input = stripped,
                userName = settings.userName,
                isMultiStep = true
            )
        }

        val parsed = offlineParser.parse(
            rawInput = effectiveRaw,
            wakePhrases = settings.wakePhrases,
            awaitingConfirmation = awaitingConfirmation
        )

        return when (parsed) {
            is ParsedIntent.StopSpeaking -> RoutedActionPlan.InterruptSpeech
            is ParsedIntent.ConfirmYes -> RoutedActionPlan.ConfirmPending
            is ParsedIntent.ConfirmNo -> RoutedActionPlan.CancelPending
            is ParsedIntent.MatchedCommand -> RoutedActionPlan.ExecuteSteps(
                steps = listOf(parsed.match),
                source = "OFFLINE"
            )
            is ParsedIntent.Unmatched -> RoutedActionPlan.AskGemini(
                input = parsed.cleanedInput.ifBlank { effectiveRaw.trim() },
                userName = settings.userName,
                isMultiStep = false
            )
        }
    }

    private fun isLikelyMultiStep(normalized: String): Boolean {
        if (normalized.length < 18) return false
        if (normalized.startsWith("remember ") ||
            normalized.startsWith("remind me ") ||
            normalized.startsWith("send ") ||
            normalized.startsWith("text ") ||
            normalized.startsWith("whatsapp ") ||
            normalized.startsWith("message ")
        ) {
            return false
        }

        val connectors = listOf(" and then ", " then ", " and ", " also ")
        if (connectors.none { normalized.contains(it) }) return false

        val clauses = normalized.split(Regex("\\b(?:and then|then|and|also)\\b"))
            .map { it.trim() }
            .filter { it.length >= 4 }

        if (clauses.size < 2) return false
        val clausesWithActions = clauses.count { clause ->
            actionVerbs.any { verb -> clause.contains(verb) }
        }
        return clausesWithActions >= 2
    }
}
