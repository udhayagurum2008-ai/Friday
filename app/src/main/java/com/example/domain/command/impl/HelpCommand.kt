package com.example.domain.command.impl

import com.example.domain.command.CommandCategory
import com.example.domain.command.CommandMatch
import com.example.domain.command.CommandResult
import com.example.domain.command.FridayCommand
import com.example.domain.command.ToolDescriptor
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class HelpCommand @Inject constructor() : FridayCommand {

    override val id: String = "help_guide"
    override val displayName: String = "Things You Can Say"
    override val category: CommandCategory = CommandCategory.STATUS
    override val priority: Int = 80

    override val keywords: List<String> = listOf(
        "what can you do", "things you can say", "help", "commands", "who are you"
    )

    override val examplePhrases: List<String> = listOf(
        "What can you do?",
        "Things you can say",
        "Who are you?"
    )

    override val toolDescriptor: ToolDescriptor = ToolDescriptor(
        name = "help_guide",
        description = "Explain Friday's capabilities or open the Things You Can Say guide."
    )

    override fun parse(normalizedInput: String, rawInput: String): CommandMatch? {
        return when {
            normalizedInput.contains("who are you") || normalizedInput.contains("introduce yourself") -> {
                CommandMatch(this, mapOf("mode" to "intro"), 0.94f, "Introduce Friday")
            }
            normalizedInput.contains("what can you do") ||
                normalizedInput.contains("things you can say") ||
                normalizedInput == "help" ||
                normalizedInput.contains("show commands") -> {
                CommandMatch(this, mapOf("mode" to "guide"), 0.94f, "Open command guide")
            }
            else -> null
        }
    }

    override suspend fun execute(params: Map<String, String>, userName: String): CommandResult {
        return if (params["mode"] == "intro") {
            CommandResult.Success(
                spokenResponse = "I'm Friday, your hands-free personal assistant, $userName. Fast on-device control right now, and ready to grow smarter with you.",
                commandId = id
            )
        } else {
            CommandResult.Success(
                spokenResponse = "Right now I can open apps, play Spotify, place calls, toggle your flashlight, adjust volume, set alarms or timers, and check device status — opening your command guide, $userName.",
                commandId = id,
                navigateToRoute = "things_to_say"
            )
        }
    }
}
