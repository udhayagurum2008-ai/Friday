package com.example.domain.command.impl

import com.example.data.repository.FridayHistoryRepository
import com.example.data.repository.FridayMemoryRepository
import com.example.domain.command.CommandCategory
import com.example.domain.command.CommandMatch
import com.example.domain.command.CommandResult
import com.example.domain.command.FridayCommand
import com.example.domain.command.ToolDescriptor
import com.example.domain.command.ToolParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PersonalMemoryCommand @Inject constructor(
    private val memoryRepository: FridayMemoryRepository,
    private val historyRepository: FridayHistoryRepository
) : FridayCommand {

    override val id: String = "personal_memory"
    override val displayName: String = "Personal Memory"
    override val category: CommandCategory = CommandCategory.MEMORY
    override val priority: Int = 93

    override val keywords: List<String> = listOf(
        "remember", "what did i ask you to remember", "where is my", "recall", "forget everything"
    )

    override val examplePhrases: List<String> = listOf(
        "Remember my bike is parked at B2",
        "Where is my bike parked?",
        "What do you remember about me?",
        "Forget everything"
    )

    override val toolDescriptor: ToolDescriptor = ToolDescriptor(
        name = "personal_memory",
        description = "Store an encrypted personal fact on device, recall saved facts matching a query, or wipe memory.",
        parameters = listOf(
            ToolParameterSpec("action", "string", "remember, recall, or forget_all"),
            ToolParameterSpec("fact_or_query", "string", "Fact to remember or query to recall", required = false)
        )
    )

    private val rememberRegex = Regex("^(?:please\\s+)?remember\\s+(?:that\\s+)?(.+)$")
    private val recallRegex = Regex("^(?:what do you remember|what did i (?:tell|ask) you to remember|recall|do you remember)(?:\\s+(?:about\\s+)?(.*))?$")
    private val forgetAllRegex = Regex("^(?:forget\\s+everything|wipe\\s+my\\s+memory|delete\\s+all\\s+memories)$")

    override fun parse(normalizedInput: String, rawInput: String): CommandMatch? {
        if (forgetAllRegex.matches(normalizedInput)) {
            return CommandMatch(this, mapOf("action" to "forget_all"), 0.96f, "Wipe personal memory & history")
        }
        rememberRegex.find(normalizedInput)?.let { m ->
            val fact = m.groupValues[1].trim()
            if (fact.isNotBlank()) {
                return CommandMatch(
                    this,
                    mapOf("action" to "remember", "fact_or_query" to fact),
                    0.95f,
                    "Remember encrypted fact"
                )
            }
        }
        recallRegex.find(normalizedInput)?.let { m ->
            val q = m.groupValues[1].trim()
            return CommandMatch(
                this,
                mapOf("action" to "recall", "fact_or_query" to q),
                0.93f,
                if (q.isNotBlank()) "Recall '$q'" else "Recall memories"
            )
        }
        return null
    }

    override suspend fun execute(params: Map<String, String>, userName: String): CommandResult {
        return when (params["action"]) {
            "remember" -> {
                val fact = params["fact_or_query"]?.trim().orEmpty()
                if (fact.isBlank()) {
                    return CommandResult.Error("What would you like me to remember, $userName?", id)
                }
                memoryRepository.remember(fact)
                CommandResult.Success(
                    spokenResponse = "Got it — I've encrypted and saved that: $fact, $userName.",
                    commandId = id
                )
            }

            "forget_all" -> CommandResult.NeedsConfirmation(
                spokenPrompt = "Are you sure you want me to erase all saved memories and conversation history, $userName?",
                title = "Forget Everything?",
                detail = "Permanently clears all encrypted personal memories and chat history from this device.",
                confirmLabel = "Erase All",
                commandId = id,
                onConfirm = {
                    memoryRepository.clearAllMemories()
                    historyRepository.clearHistory()
                    CommandResult.Success("Done — all personal memories and history have been wiped clean, $userName.", commandId = id)
                }
            )

            else -> {
                val query = params["fact_or_query"]?.trim().orEmpty()
                val matches = memoryRepository.recall(query)
                if (matches.isEmpty()) {
                    val suffix = if (query.isNotBlank()) " about $query" else ""
                    return CommandResult.Success("I don't have anything saved$suffix yet, $userName.", commandId = id)
                }
                val summary = matches.take(3).joinToString(". ") { it.fact }
                CommandResult.Success("Here's what I remember, $userName: $summary.", commandId = id)
            }
        }
    }
}
