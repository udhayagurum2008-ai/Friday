package com.example.domain.command.impl

import com.example.core.ai.FridayGeminiBrain
import com.example.data.local.FridayPreferencesRepository
import com.example.domain.command.CommandCategory
import com.example.domain.command.CommandMatch
import com.example.domain.command.CommandResult
import com.example.domain.command.FridayCommand
import com.example.domain.command.ToolDescriptor
import com.example.domain.command.ToolParameterSpec
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

/**
 * Hands-free Study Helper powered by Pomodoro focus timers + Gemini tutoring:
 * - "Start Pomodoro" / "Start a 25 minute study session"
 * - "Quiz me on [topic]"
 * - "Explain [topic] simply" / "Give me study flashcards for [topic]"
 */
@Singleton
class StudyHelperCommand @Inject constructor(
    private val preferencesRepository: FridayPreferencesRepository,
    private val alarmTimerCommand: AlarmTimerCommand,
    private val geminiBrainProvider: Provider<FridayGeminiBrain>
) : FridayCommand {

    override val id: String = "study_helper"
    override val displayName: String = "Study Helper & Pomodoro"
    override val category: CommandCategory = CommandCategory.PRODUCTIVITY
    override val priority: Int = 89

    override val keywords: List<String> = listOf(
        "pomodoro", "study timer", "study session", "quiz me", "flashcards", "explain simply"
    )

    override val examplePhrases: List<String> = listOf(
        "Start Pomodoro",
        "Quiz me on photosynthesis",
        "Explain recursion simply",
        "Create study flashcards on World War 2"
    )

    override val toolDescriptor: ToolDescriptor = ToolDescriptor(
        name = "study_helper",
        description = "Start a Pomodoro focus study timer, run a quick voice quiz on a topic, generate spoken flashcards, or explain a concept simply.",
        parameters = listOf(
            ToolParameterSpec("mode", "string", "One of: pomodoro, quiz, flashcards, explain"),
            ToolParameterSpec("topic", "string", "Study topic or subject", required = false),
            ToolParameterSpec("minutes", "integer", "Pomodoro duration in minutes (default 25)", required = false)
        )
    )

    override fun parse(normalizedInput: String, rawInput: String): CommandMatch? {
        if (normalizedInput.contains("pomodoro") || normalizedInput.contains("study timer") || normalizedInput.contains("study session")) {
            val mins = Regex("(\\d+)\\s*(?:min|minute)").find(normalizedInput)?.groupValues?.get(1) ?: "25"
            return CommandMatch(
                this,
                mapOf("mode" to "pomodoro", "minutes" to mins),
                0.93f,
                "Pomodoro study timer (${mins}m)"
            )
        }

        Regex("^quiz\\s+me\\s+(?:on|about)\\s+(.+)$").find(normalizedInput)?.let { m ->
            val topic = m.groupValues[1].trim()
            if (topic.isNotBlank()) {
                return CommandMatch(this, mapOf("mode" to "quiz", "topic" to topic), 0.92f, "Voice quiz: $topic")
            }
        }

        Regex("^(?:create|make|give me)\\s+(?:study\\s+)?flashcards\\s+(?:on|for|about)\\s+(.+)$").find(normalizedInput)?.let { m ->
            val topic = m.groupValues[1].trim()
            if (topic.isNotBlank()) {
                return CommandMatch(this, mapOf("mode" to "flashcards", "topic" to topic), 0.91f, "Flashcards: $topic")
            }
        }

        Regex("^explain\\s+(.+?)\\s+(?:simply|like im 5|like i m 5|for beginners)$").find(normalizedInput)?.let { m ->
            val topic = m.groupValues[1].trim()
            if (topic.isNotBlank()) {
                return CommandMatch(this, mapOf("mode" to "explain", "topic" to topic), 0.91f, "Explain simply: $topic")
            }
        }

        return null
    }

    override suspend fun execute(params: Map<String, String>, userName: String): CommandResult {
        val mode = params["mode"]?.lowercase()?.trim() ?: "pomodoro"
        val topic = params["topic"]?.trim().orEmpty()

        if (mode == "pomodoro") {
            val mins = params["minutes"]?.toIntOrNull()?.coerceIn(1, 120) ?: 25
            val seconds = mins * 60
            preferencesRepository.setActiveTimer(
                label = "Pomodoro Focus",
                endEpochMs = System.currentTimeMillis() + seconds * 1000L
            )
            alarmTimerCommand.execute(
                mapOf("kind" to "timer", "seconds" to seconds.toString(), "label" to "Pomodoro Focus"),
                userName
            )
            return CommandResult.Success(
                spokenResponse = "Starting a $mins minute Pomodoro focus session, $userName. Stay sharp — I'll let you know when it's break time.",
                commandId = id
            )
        }

        if (topic.isBlank()) {
            return CommandResult.Error("Tell me which study topic you want to practice, $userName.", id)
        }

        val brain = geminiBrainProvider.get()
        val prompt = when (mode) {
            "quiz" -> "Act as a crisp voice tutor for $userName. Ask 1 clear, engaging quiz question about '$topic' (with 3 short options A, B, C) and invite $userName to answer aloud. Do not give the answer yet."
            "flashcards" -> "Give 3 ultra-short spoken study flashcards (Question followed by 1-line Answer) for '$topic' in plain speech without markdown."
            else -> "Explain '$topic' to $userName using a simple real-world analogy in 2-3 clear spoken sentences with no markdown."
        }

        val res = brain.summarizeScreenText(screenText = topic, question = prompt, userName = userName)
        return res.fold(
            onSuccess = { answer -> CommandResult.Success(answer, commandId = id) },
            onFailure = { err ->
                CommandResult.Error(
                    spokenResponse = err.localizedMessage ?: "You're offline right now, $userName — Pomodoro timers work offline, while AI study quizzes need internet.",
                    commandId = id
                )
            }
        )
    }
}
