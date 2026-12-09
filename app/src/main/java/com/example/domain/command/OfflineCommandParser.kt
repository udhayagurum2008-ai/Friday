package com.example.domain.command

import javax.inject.Inject
import javax.inject.Singleton

sealed class ParsedIntent {
    data object StopSpeaking : ParsedIntent()
    data object ConfirmYes : ParsedIntent()
    data object ConfirmNo : ParsedIntent()
    data class MatchedCommand(val match: CommandMatch) : ParsedIntent()
    data class Unmatched(val cleanedInput: String) : ParsedIntent()
}

@Singleton
class OfflineCommandParser @Inject constructor(
    private val registry: CommandRegistry
) {
    private val stopPhrases = setOf(
        "stop", "friday stop", "be quiet", "shut up", "silence", "never mind", "nevermind",
        "nillu", "pothum", "ruko", "bas", "chup"
    )
    private val yesPhrases = setOf(
        "yes", "yeah", "yep", "yup", "sure", "ok", "okay", "do it", "go ahead", "confirm", "please do", "yes please",
        "aama", "aamam", "seri", "sari", "haan", "ha", "theek hai", "kar do"
    )
    private val noPhrases = setOf(
        "no", "nope", "nah", "cancel", "dont", "don t", "abort", "never mind", "stop",
        "illa", "illai", "vendam", "nahi", "mat karo", "rehne do"
    )

    fun stripWakePrefix(input: String, wakePhrases: List<String>): String {
        var cleaned = FuzzyMatcher.normalize(input)
        val prefixes = (wakePhrases + listOf("ok friday", "okay friday", "hey friday", "friday"))
            .map { FuzzyMatcher.normalize(it) }
            .sortedByDescending { it.length }

        for (prefix in prefixes) {
            if (cleaned.startsWith("$prefix ")) {
                cleaned = cleaned.removePrefix("$prefix ").trim()
                break
            }
        }
        return cleaned
    }

    fun parse(
        rawInput: String,
        wakePhrases: List<String> = listOf("ok friday", "hey friday"),
        awaitingConfirmation: Boolean = false
    ): ParsedIntent {
        val stripped = stripWakePrefix(rawInput, wakePhrases)
        if (stripped.isBlank()) return ParsedIntent.Unmatched("")

        if (awaitingConfirmation) {
            if (stripped in yesPhrases || yesPhrases.any { stripped.startsWith("$it ") }) {
                return ParsedIntent.ConfirmYes
            }
            if (stripped in noPhrases || noPhrases.any { stripped.startsWith("$it ") }) {
                return ParsedIntent.ConfirmNo
            }
        }

        if (stripped in stopPhrases) {
            return ParsedIntent.StopSpeaking
        }

        val withSynonyms = FuzzyMatcher.normalizeWithSynonyms(stripped)

        var bestMatch: CommandMatch? = null
        for (cmd in registry.allCommands) {
            val directMatch = cmd.parse(stripped, rawInput)
            val synMatch = if (withSynonyms != stripped) {
                cmd.parse(withSynonyms, rawInput)
            } else {
                null
            }
            val candidate = when {
                directMatch != null && synMatch != null ->
                    if (synMatch.confidence > directMatch.confidence) synMatch else directMatch
                else -> directMatch ?: synMatch ?: continue
            }
            if (bestMatch == null ||
                candidate.confidence > bestMatch.confidence ||
                (candidate.confidence == bestMatch.confidence && candidate.command.priority > bestMatch.command.priority)
            ) {
                bestMatch = candidate
            }
        }

        return if (bestMatch != null) {
            ParsedIntent.MatchedCommand(bestMatch)
        } else {
            ParsedIntent.Unmatched(stripped)
        }
    }
}
