package com.example.domain.command

enum class CommandCategory(val title: String) {
    APPS("Apps"),
    MUSIC("Music & Media"),
    CALLS("Calls & Contacts"),
    MESSAGES("Messages & Notifications"),
    DEVICE("Flashlight & Volume"),
    ALARMS_TIMERS("Alarms & Timers"),
    PRODUCTIVITY("Reminders & Calendar"),
    NAVIGATION("Weather & Navigation"),
    SCREEN_CONTROL("Screen, Camera & Vision"),
    SYSTEM("System & Clipboard"),
    MEMORY("Personal Memory"),
    STATUS("Time, Math & Status")
}

data class ToolParameterSpec(
    val name: String,
    val type: String,
    val description: String,
    val required: Boolean = true
)

/**
 * Gemini function-calling schema descriptor owned by each command plugin.
 * Phase 2 Brain reads this directly from CommandRegistry to register Gemini tools automatically.
 */
data class ToolDescriptor(
    val name: String,
    val description: String,
    val parameters: List<ToolParameterSpec> = emptyList()
)

data class CommandMatch(
    val command: FridayCommand,
    val params: Map<String, String>,
    val confidence: Float,
    val summary: String
)

sealed class CommandResult {
    data class Success(
        val spokenResponse: String,
        val displayResponse: String = spokenResponse,
        val commandId: String,
        val navigateToRoute: String? = null
    ) : CommandResult()

    data class NeedsConfirmation(
        val spokenPrompt: String,
        val title: String,
        val detail: String,
        val confirmLabel: String = "Yes, do it",
        val commandId: String,
        val onConfirm: suspend () -> CommandResult
    ) : CommandResult()

    data class PermissionRequired(
        val permission: String,
        val spokenResponse: String,
        val commandId: String
    ) : CommandResult()

    data class Error(
        val spokenResponse: String,
        val commandId: String = "unknown"
    ) : CommandResult()
}

/**
 * Plugin-style command contract: each command is a self-contained class carrying its
 * keywords, offline regex/fuzzy parser, Gemini tool descriptor, and executor.
 */
interface FridayCommand {
    val id: String
    val displayName: String
    val category: CommandCategory
    val priority: Int
    val keywords: List<String>
    val examplePhrases: List<String>
    val toolDescriptor: ToolDescriptor

    fun parse(normalizedInput: String, rawInput: String): CommandMatch?

    suspend fun execute(params: Map<String, String>, userName: String): CommandResult
}
