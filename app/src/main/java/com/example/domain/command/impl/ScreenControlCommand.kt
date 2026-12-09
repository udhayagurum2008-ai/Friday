package com.example.domain.command.impl

import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.example.core.ai.FridayGeminiBrain
import com.example.domain.command.CommandCategory
import com.example.domain.command.CommandMatch
import com.example.domain.command.CommandResult
import com.example.domain.command.FridayCommand
import com.example.domain.command.ToolDescriptor
import com.example.domain.command.ToolParameterSpec
import com.example.service.AccessibilityBridge
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

/**
 * Screen intelligence & hands-free phone control via [AccessibilityBridge] + Gemini Vision:
 * - read_screen / summarize_screen / explain_screen (API 30+ screenshot -> Gemini Vision!)
 * - tap_on(text), scroll(up|down|left|right)
 * - global_action(back|home|recents|notifications|quick_settings|screenshot|lock|close_app)
 */
@Singleton
class ScreenControlCommand @Inject constructor(
    @ApplicationContext private val context: Context,
    private val accessibilityBridge: AccessibilityBridge,
    private val geminiBrainProvider: Provider<FridayGeminiBrain>
) : FridayCommand {

    override val id: String = "screen_control"
    override val displayName: String = "Screen Control & Intelligence"
    override val category: CommandCategory = CommandCategory.SCREEN_CONTROL
    override val priority: Int = 92

    override val keywords: List<String> = listOf(
        "read screen", "summarize screen", "explain screen", "tap", "scroll",
        "go back", "go home", "recent apps", "screenshot", "lock screen", "close app"
    )

    override val examplePhrases: List<String> = listOf(
        "Read this screen",
        "Summarize this page",
        "Explain what's on my screen",
        "Scroll down",
        "Tap Settings",
        "Go back",
        "Take a screenshot",
        "Lock screen"
    )

    override val toolDescriptor: ToolDescriptor = ToolDescriptor(
        name = "screen_control",
        description = "Control the phone screen or analyze what is currently displayed using Accessibility & Gemini Vision.",
        parameters = listOf(
            ToolParameterSpec(
                name = "action",
                type = "string",
                description = "One of: read_screen, explain_screen, tap_on, scroll, back, home, recents, notifications, screenshot, lock, close_app"
            ),
            ToolParameterSpec(
                name = "target_or_question",
                type = "string",
                description = "Visible text to tap (for tap_on), direction up/down/left/right (for scroll), or question to ask about the screen (for explain_screen)",
                required = false
            )
        )
    )

    override fun parse(normalizedInput: String, rawInput: String): CommandMatch? {
        // Global actions
        when {
            normalizedInput in setOf("go back", "back", "press back", "navigate back") ->
                return match("back", "", "Go back")
            normalizedInput in setOf("go home", "home screen", "go to home", "go to home screen") ->
                return match("home", "", "Go home")
            normalizedInput in setOf("close app", "close this app", "exit app", "minimize app") ->
                return match("close_app", "", "Close current app")
            normalizedInput in setOf("recent apps", "open recents", "show recent apps", "app switcher") ->
                return match("recents", "", "Open recent apps")
            normalizedInput in setOf("open notification shade", "pull down notifications", "show notification panel") ->
                return match("notifications", "", "Open notification shade")
            normalizedInput.contains("take a screenshot") || normalizedInput == "screenshot" || normalizedInput == "take screenshot" ->
                return match("screenshot", "", "Take screenshot")
            normalizedInput in setOf("lock screen", "lock phone", "lock my phone", "turn off screen") ->
                return match("lock", "", "Lock screen")
        }

        // Scroll gestures
        Regex("^(?:scroll|swipe)\\s+(down|up|left|right)$").find(normalizedInput)?.let { m ->
            val dir = m.groupValues[1]
            return match("scroll", dir, "Scroll $dir")
        }

        // Tap by visible text
        Regex("^(?:tap|click|press)(?:\\s+on)?\\s+(.+)$").find(normalizedInput)?.let { m ->
            val target = m.groupValues[1].trim()
            if (target.isNotBlank() && target != "back" && target != "home") {
                return match("tap_on", target, "Tap \"$target\"")
            }
        }

        // Read screen
        if (normalizedInput.contains("read this screen") ||
            normalizedInput.contains("read the screen") ||
            normalizedInput.contains("read my screen") ||
            normalizedInput == "read screen"
        ) {
            return match("read_screen", "", "Read current screen")
        }

        // Summarize / Explain screen with Gemini Vision
        if (normalizedInput.contains("summarize this page") ||
            normalizedInput.contains("summarize this screen") ||
            normalizedInput.contains("summarize the screen") ||
            normalizedInput.contains("explain this screen") ||
            normalizedInput.contains("explain my screen") ||
            normalizedInput.contains("what is on my screen") ||
            normalizedInput.contains("what s on my screen") ||
            normalizedInput.contains("whats on my screen") ||
            normalizedInput.contains("explain this question on my screen")
        ) {
            return match("explain_screen", rawInput.trim(), "Explain screen with Gemini Vision")
        }

        return null
    }

    private fun match(action: String, arg: String, summary: String): CommandMatch =
        CommandMatch(
            command = this,
            params = mapOf("action" to action, "target_or_question" to arg),
            confidence = 0.94f,
            summary = summary
        )

    override suspend fun execute(params: Map<String, String>, userName: String): CommandResult {
        if (!accessibilityBridge.isAccessibilityEnabled()) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            return CommandResult.Error(
                spokenResponse = "Please enable Friday Screen Control in Accessibility Settings, $userName — I just opened it for you.",
                commandId = id
            )
        }

        val action = params["action"]?.lowercase()?.trim().orEmpty()
        val arg = params["target_or_question"]?.trim().orEmpty()

        return when (action) {
            "read_screen" -> {
                accessibilityBridge.readScreenText(maxChars = 700).fold(
                    onSuccess = { text ->
                        val spoken = text.replace("\n", ". ").take(450)
                        CommandResult.Success(
                            spokenResponse = "On your screen: $spoken",
                            displayResponse = text,
                            commandId = id
                        )
                    },
                    onFailure = { CommandResult.Error(it.localizedMessage ?: "Couldn't read the screen.", id) }
                )
            }

            "explain_screen" -> handleExplainScreen(arg, userName)

            "tap_on" -> {
                accessibilityBridge.tapByText(arg).fold(
                    onSuccess = { CommandResult.Success(it, commandId = id) },
                    onFailure = { CommandResult.Error(it.localizedMessage ?: "Couldn't tap $arg.", id) }
                )
            }

            "scroll" -> {
                accessibilityBridge.scroll(arg.ifBlank { "down" }).fold(
                    onSuccess = { CommandResult.Success(it, commandId = id) },
                    onFailure = { CommandResult.Error(it.localizedMessage ?: "Couldn't scroll.", id) }
                )
            }

            "back", "home", "recents", "notifications", "quick_settings", "screenshot", "lock", "close_app" -> {
                accessibilityBridge.performGlobal(action).fold(
                    onSuccess = { CommandResult.Success(it, commandId = id) },
                    onFailure = { CommandResult.Error(it.localizedMessage ?: "Action failed.", id) }
                )
            }

            else -> CommandResult.Error("Tell me what screen action you want, like 'scroll down', 'go back', or 'explain my screen'.", id)
        }
    }

    private suspend fun handleExplainScreen(question: String, userName: String): CommandResult {
        val brain = geminiBrainProvider.get()
        // Try real API 30+ screenshot -> Gemini Vision first
        val screenshotResult = accessibilityBridge.captureScreenshotBitmap()
        val bitmap = screenshotResult.getOrNull()
        if (bitmap != null) {
            return try {
                val visionResult = brain.analyzeImage(bitmap, question, userName)
                visionResult.fold(
                    onSuccess = { answer -> CommandResult.Success(answer, commandId = id) },
                    onFailure = { err ->
                        // Fall back to reading accessibility tree text if Vision failed
                        fallbackScreenTextSummary(brain, question, userName, err.localizedMessage)
                    }
                )
            } finally {
                bitmap.recycle()
            }
        }
        return fallbackScreenTextSummary(brain, question, userName, screenshotResult.exceptionOrNull()?.localizedMessage)
    }

    private suspend fun fallbackScreenTextSummary(
        brain: FridayGeminiBrain,
        question: String,
        userName: String,
        priorError: String?
    ): CommandResult {
        val text = accessibilityBridge.readScreenText().getOrNull()
            ?: return CommandResult.Error(
                spokenResponse = priorError ?: "I couldn't capture or read the screen right now, $userName.",
                commandId = id
            )

        val summary = brain.summarizeScreenText(text, question, userName)
        return summary.fold(
            onSuccess = { CommandResult.Success(it, commandId = id) },
            onFailure = {
                CommandResult.Success(
                    spokenResponse = "Here is the text on your screen: ${text.replace("\n", ". ").take(360)}",
                    displayResponse = text,
                    commandId = id
                )
            }
        )
    }
}
