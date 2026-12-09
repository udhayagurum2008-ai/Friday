package com.example.domain.command.impl

import com.example.core.ai.FridayGeminiBrain
import com.example.core.ai.GeminiTurnResult
import com.example.data.local.RoutineEntity
import com.example.data.repository.FridayRoutineRepository
import com.example.domain.command.CommandCategory
import com.example.domain.command.CommandMatch
import com.example.domain.command.CommandResult
import com.example.domain.command.FridayCommand
import com.example.domain.command.OfflineCommandParser
import com.example.domain.command.ParsedIntent
import com.example.domain.command.ToolDescriptor
import com.example.domain.command.ToolParameterSpec
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

/**
 * Executes multi-step voice routines (e.g., "Good Morning", "Study Mode", "Sleep Mode",
 * "Driving Mode", or any user-created routine in Room) sequentially!
 */
@Singleton
class RoutineCommand @Inject constructor(
    private val routineRepository: FridayRoutineRepository,
    private val offlineParserProvider: Provider<OfflineCommandParser>,
    private val geminiBrainProvider: Provider<FridayGeminiBrain>
) : FridayCommand {

    override val id: String = "run_routine"
    override val displayName: String = "Routines & Modes"
    override val category: CommandCategory = CommandCategory.PRODUCTIVITY
    override val priority: Int = 94

    override val keywords: List<String> = listOf(
        "run routine", "start routine", "good morning", "study mode", "sleep mode", "driving mode"
    )

    override val examplePhrases: List<String> = listOf(
        "Good morning",
        "Start study mode",
        "Activate sleep mode",
        "Run routine Driving Mode"
    )

    override val toolDescriptor: ToolDescriptor = ToolDescriptor(
        name = "run_routine",
        description = "Execute a multi-step Friday routine by name (such as Good Morning, Study Mode, Sleep Mode, Driving Mode, or any custom routine).",
        parameters = listOf(
            ToolParameterSpec("name", "string", "Routine name or trigger phrase")
        )
    )

    override fun parse(normalizedInput: String, rawInput: String): CommandMatch? {
        Regex("^(?:run|start|activate|trigger)\\s+(?:the\\s+)?(?:routine\\s+)?(.+?)(?:\\s+routine)?$").find(normalizedInput)?.let { m ->
            val name = m.groupValues[1].trim()
            if (name in setOf("good morning", "study mode", "sleep mode", "driving mode") ||
                normalizedInput.contains("routine")
            ) {
                return CommandMatch(this, mapOf("name" to name), 0.95f, "Run routine: $name")
            }
        }

        val quickModes = setOf("good morning", "study mode", "sleep mode", "driving mode", "night mode")
        if (normalizedInput in quickModes) {
            val mapped = if (normalizedInput == "night mode") "sleep mode" else normalizedInput
            return CommandMatch(this, mapOf("name" to mapped), 0.95f, "Run routine: $mapped")
        }

        return null
    }

    override suspend fun execute(params: Map<String, String>, userName: String): CommandResult {
        val query = params["name"]?.trim().orEmpty()
        if (query.isBlank()) {
            return CommandResult.Error("Tell me which routine to run, $userName, such as Good Morning or Study Mode.", id)
        }
        val routine = routineRepository.findRoutineByNameOrPhrase(query)
            ?: return CommandResult.Error(
                spokenResponse = "I couldn't find an enabled routine named \"$query\", $userName. You can create one in Routines.",
                commandId = id
            )
        return executeRoutineEntity(routine, userName)
    }

    suspend fun executeRoutineEntity(routine: RoutineEntity, userName: String): CommandResult {
        val steps = routine.steps
        if (steps.isEmpty()) {
            return CommandResult.Error("Routine ${routine.name} has no steps configured.", id)
        }

        val parser = offlineParserProvider.get()
        val summaries = mutableListOf<String>()
        for (stepText in steps) {
            // Avoid infinite recursion if a routine references itself
            if (stepText.contains("routine", ignoreCase = true) || stepText.equals(routine.triggerPhrase, ignoreCase = true)) {
                continue
            }
            when (val parsed = parser.parse(stepText)) {
                is ParsedIntent.MatchedCommand -> {
                    val res = runCatching { parsed.match.command.execute(parsed.match.params, userName) }.getOrNull()
                    when (res) {
                        is CommandResult.Success -> summaries.add(res.spokenResponse)
                        is CommandResult.Error -> summaries.add(res.spokenResponse)
                        else -> Unit
                    }
                }
                is ParsedIntent.Unmatched -> {
                    val ai = geminiBrainProvider.get().process(stepText, userName)
                    if (ai is GeminiTurnResult.Answer) {
                        summaries.add(ai.spokenResponse)
                    }
                }
                else -> Unit
            }
        }

        val combined = summaries.joinToString(" ").ifBlank { "All steps finished." }
        return CommandResult.Success(
            spokenResponse = "${routine.name} complete. $combined",
            displayResponse = "${routine.name} (${steps.size} steps):\n" + summaries.joinToString("\n• ", prefix = "• "),
            commandId = id
        )
    }
}
