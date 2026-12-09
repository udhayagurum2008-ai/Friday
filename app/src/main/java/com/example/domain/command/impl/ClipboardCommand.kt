package com.example.domain.command.impl

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import com.example.domain.command.CommandCategory
import com.example.domain.command.CommandMatch
import com.example.domain.command.CommandResult
import com.example.domain.command.FridayCommand
import com.example.domain.command.ToolDescriptor
import com.example.domain.command.ToolParameterSpec
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ClipboardCommand @Inject constructor(
    @ApplicationContext private val context: Context
) : FridayCommand {

    override val id: String = "clipboard"
    override val displayName: String = "Clipboard"
    override val category: CommandCategory = CommandCategory.SYSTEM
    override val priority: Int = 83

    override val keywords: List<String> = listOf("clipboard", "copy")

    override val examplePhrases: List<String> = listOf(
        "Read my clipboard",
        "Copy hello world to clipboard"
    )

    override val toolDescriptor: ToolDescriptor = ToolDescriptor(
        name = "clipboard",
        description = "Read the current clipboard text or copy text to the clipboard.",
        parameters = listOf(
            ToolParameterSpec("action", "string", "read or copy"),
            ToolParameterSpec("text", "string", "Text to copy when action is copy", required = false)
        )
    )

    override fun parse(normalizedInput: String, rawInput: String): CommandMatch? {
        if (normalizedInput.contains("read my clipboard") ||
            normalizedInput.contains("what is on my clipboard") ||
            normalizedInput.contains("whats on my clipboard") ||
            normalizedInput == "read clipboard"
        ) {
            return CommandMatch(this, mapOf("action" to "read"), 0.92f, "Read clipboard")
        }

        Regex("^copy\\s+(.+?)(?:\\s+to\\s+clipboard)?$").find(normalizedInput)?.let { m ->
            val text = m.groupValues[1].trim()
            if (text.isNotBlank() && text != "that") {
                return CommandMatch(this, mapOf("action" to "copy", "text" to text), 0.89f, "Copy to clipboard")
            }
        }
        return null
    }

    override suspend fun execute(params: Map<String, String>, userName: String): CommandResult {
        val cm = context.getSystemService(ClipboardManager::class.java)
            ?: return CommandResult.Error("Clipboard service unavailable.", id)

        return when (params["action"]?.lowercase()) {
            "copy" -> {
                val text = params["text"]?.trim().orEmpty()
                if (text.isBlank()) {
                    CommandResult.Error("Tell me what text to copy, $userName.", id)
                } else {
                    cm.setPrimaryClip(ClipData.newPlainText("Friday", text))
                    CommandResult.Success("Copied \"$text\" to your clipboard, $userName.", commandId = id)
                }
            }
            else -> {
                val clip = cm.primaryClip
                val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
                if (text.isNullOrBlank()) {
                    CommandResult.Success("Your clipboard is currently empty, $userName.", commandId = id)
                } else {
                    CommandResult.Success("Your clipboard says: ${text.take(300)}", displayResponse = text, commandId = id)
                }
            }
        }
    }
}
