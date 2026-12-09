package com.example.domain.command.impl

import com.example.core.vision.OnDeviceVisionProcessor
import com.example.domain.command.CommandCategory
import com.example.domain.command.CommandMatch
import com.example.domain.command.CommandResult
import com.example.domain.command.FridayCommand
import com.example.domain.command.ToolDescriptor
import com.example.domain.command.ToolParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * On-device ML Kit Language Identification & Translation command.
 * Supports offline translation once the compact language pack is cached on device.
 */
@Singleton
class TranslateCommand @Inject constructor(
    private val visionProcessor: OnDeviceVisionProcessor
) : FridayCommand {

    override val id: String = "translate"
    override val displayName: String = "On-Device Translation"
    override val category: CommandCategory = CommandCategory.STATUS
    override val priority: Int = 86

    override val keywords: List<String> = listOf("translate", "in tamil", "in hindi", "in spanish", "in french")

    override val examplePhrases: List<String> = listOf(
        "Translate good morning to Tamil",
        "Translate how are you to Hindi",
        "Translate thank you to Spanish"
    )

    override val toolDescriptor: ToolDescriptor = ToolDescriptor(
        name = "translate",
        description = "Translate text into a target language using on-device ML Kit Translation.",
        parameters = listOf(
            ToolParameterSpec("text", "string", "Text phrase to translate"),
            ToolParameterSpec("language", "string", "Target language name or code (e.g., Tamil, Hindi, Spanish, French, English)")
        )
    )

    override fun parse(normalizedInput: String, rawInput: String): CommandMatch? {
        if (normalizedInput.contains("camera")) return null
        val regex = Regex("^translate\\s+(.+?)\\s+(?:to|into|in)\\s+([a-z]+)$")
        val match = regex.find(normalizedInput) ?: return null
        val phrase = match.groupValues[1].trim()
        val lang = match.groupValues[2].trim()
        if (phrase.isBlank() || lang.isBlank()) return null
        return CommandMatch(
            command = this,
            params = mapOf("text" to phrase, "language" to lang),
            confidence = 0.91f,
            summary = "Translate -> $lang"
        )
    }

    override suspend fun execute(params: Map<String, String>, userName: String): CommandResult {
        val text = params["text"]?.trim().orEmpty()
        val language = params["language"]?.trim().orEmpty()
        if (text.isBlank() || language.isBlank()) {
            return CommandResult.Error("Tell me what phrase to translate and which language, $userName.", id)
        }

        val result = visionProcessor.translateOnDevice(text, language)
        return result.fold(
            onSuccess = { translated ->
                val prettyLang = language.replaceFirstChar { it.uppercase() }
                CommandResult.Success(
                    spokenResponse = "In $prettyLang, \"$text\" is: $translated",
                    displayResponse = "$text -> ($prettyLang) $translated",
                    commandId = id
                )
            },
            onFailure = { err ->
                CommandResult.Error(
                    spokenResponse = "Couldn't translate to $language right now: ${err.localizedMessage ?: "model download needed"}",
                    commandId = id
                )
            }
        )
    }
}
