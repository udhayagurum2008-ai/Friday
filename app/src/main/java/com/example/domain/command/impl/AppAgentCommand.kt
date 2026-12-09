package com.example.domain.command.impl

import com.example.core.ai.FridayGeminiBrain
import com.example.core.diagnostics.FridayTelemetryStore
import com.example.data.local.FridayPreferencesRepository
import com.example.domain.command.CommandCategory
import com.example.domain.command.CommandMatch
import com.example.domain.command.CommandResult
import com.example.domain.command.FridayCommand
import com.example.domain.command.ToolDescriptor
import com.example.domain.command.ToolParameterSpec
import com.example.service.AccessibilityBridge
import kotlinx.coroutines.delay
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

/**
 * Experimental App Agent Mode:
 * Reads the live Android Accessibility UI hierarchy and uses Gemini to execute
 * multi-step screen interactions (tap, type, scroll, back) inside any open app,
 * pausing with explicit confirmation before risky financial or destructive taps.
 */
@Singleton
class AppAgentCommand @Inject constructor(
    private val preferencesRepository: FridayPreferencesRepository,
    private val accessibilityBridge: AccessibilityBridge,
    private val geminiBrainProvider: Provider<FridayGeminiBrain>,
    private val telemetryStore: FridayTelemetryStore
) : FridayCommand {

    override val id: String = "app_agent"
    override val displayName: String = "App Agent (Experimental)"
    override val category: CommandCategory = CommandCategory.SCREEN_CONTROL
    override val priority: Int = 92

    override val keywords: List<String> = listOf(
        "app agent", "agent", "automate", "do this on screen"
    )

    override val examplePhrases: List<String> = listOf(
        "Agent search for wireless earbuds",
        "App agent open Settings and tap Battery",
        "Automate scroll and tap Checkout"
    )

    override val toolDescriptor: ToolDescriptor = ToolDescriptor(
        name = "app_agent",
        description = "Experimental UI agent: inspect the current screen and perform up to 5 automated UI steps (tap, type, scroll, back) to accomplish a goal inside the open app.",
        parameters = listOf(
            ToolParameterSpec("goal", "string", "The user's multi-step goal inside the currently open app")
        )
    )

    private val riskyKeywords = setOf(
        "pay", "buy", "purchase", "checkout", "place order", "confirm order",
        "transfer", "send money", "delete", "remove account", "unsubscribe", "submit payment"
    )

    override fun parse(normalizedInput: String, rawInput: String): CommandMatch? {
        Regex("^(?:app\\s+agent|agent|automate|do\\s+this\\s+on\\s+screen)\\s+(.+)$").find(normalizedInput)?.let { m ->
            val goal = m.groupValues[1].trim()
            if (goal.length >= 3) {
                return CommandMatch(this, mapOf("goal" to goal), 0.94f, "App Agent: $goal")
            }
        }
        return null
    }

    override suspend fun execute(params: Map<String, String>, userName: String): CommandResult {
        val goal = params["goal"]?.trim().orEmpty()
        if (goal.isBlank()) {
            return CommandResult.Error("Tell me what you'd like App Agent to do on this screen, $userName.", id)
        }

        val settings = preferencesRepository.getCurrentSettings()
        if (!settings.appAgentEnabled) {
            return CommandResult.Error(
                spokenResponse = "Experimental App Agent is turned off, $userName. Enable App Agent Mode in Settings first.",
                commandId = id
            )
        }

        if (!accessibilityBridge.isAccessibilityEnabled()) {
            return CommandResult.Error(
                spokenResponse = "App Agent needs Friday Screen Control enabled in Android Accessibility Settings first, $userName.",
                commandId = id
            )
        }

        val brain = geminiBrainProvider.get()
        val stepsTaken = mutableListOf<String>()
        telemetryStore.record("AGENT", "Started goal: \"$goal\"")

        repeat(MAX_AGENT_STEPS) { stepIndex ->
            val snapshot = accessibilityBridge.getInteractiveScreenSnapshot().getOrElse { err ->
                telemetryStore.record("AGENT", "Snapshot error: ${err.message}", isError = true)
                return CommandResult.Error(err.message ?: "Couldn't read the active screen.", id)
            }

            val directive = brain.planNextAppAgentAction(
                goal = goal,
                screenSnapshot = snapshot,
                stepHistory = stepsTaken,
                userName = userName
            ).getOrElse { err ->
                telemetryStore.record("AGENT", "Planner error: ${err.message}", isError = true)
                return CommandResult.Error(err.message ?: "App Agent couldn't plan the next step.", id)
            }

            val verb = directive.substringBefore("|").trim().uppercase()
            val arg = directive.substringAfter("|", "").trim()
            telemetryStore.record("AGENT", "Step ${stepIndex + 1}: $verb -> $arg")

            when (verb) {
                "DONE" -> {
                    val summary = arg.ifBlank { "Completed $goal." }
                    val trail = if (stepsTaken.isEmpty()) summary else "$summary (${stepsTaken.size} UI steps)"
                    return CommandResult.Success(spokenResponse = summary, displayResponse = trail, commandId = id)
                }

                "CONFIRM" -> {
                    return CommandResult.NeedsConfirmation(
                        title = "App Agent Safety Pause",
                        detail = arg.ifBlank { "Confirm sensitive UI action for \"$goal\"" },
                        spokenPrompt = "App Agent paused for safety, $userName: ${arg.ifBlank { "sensitive action ahead" }}. Say Yes to tap it or Cancel.",
                        commandId = id,
                        confirmLabel = "Tap Now",
                        onConfirm = {
                            val tapTarget = arg.substringAfterLast("\"").ifBlank { arg }
                            accessibilityBridge.tapByText(tapTarget).fold(
                                onSuccess = { CommandResult.Success(it, commandId = id) },
                                onFailure = { CommandResult.Error(it.message ?: "Couldn't tap button.", id) }
                            )
                        }
                    )
                }

                "TAP" -> {
                    if (arg.isBlank()) {
                        return CommandResult.Error("App Agent couldn't identify which button to tap.", id)
                    }
                    if (isRiskyTap(arg)) {
                        return CommandResult.NeedsConfirmation(
                            title = "Confirm Tap: \"$arg\"",
                            detail = "App Agent wants to tap \"$arg\" while completing \"$goal\".",
                            spokenPrompt = "App Agent wants to tap $arg, $userName. Should I go ahead?",
                            commandId = id,
                            confirmLabel = "Tap \"$arg\"",
                            onConfirm = {
                                accessibilityBridge.tapByText(arg).fold(
                                    onSuccess = { CommandResult.Success(it, commandId = id) },
                                    onFailure = { CommandResult.Error(it.message ?: "Couldn't tap $arg.", id) }
                                )
                            }
                        )
                    }
                    val res = accessibilityBridge.tapByText(arg)
                    if (res.isFailure) {
                        return CommandResult.Error("App Agent stopped: ${res.exceptionOrNull()?.message ?: "couldn't tap $arg"}", id)
                    }
                    stepsTaken.add("Tapped $arg")
                    delay(750L)
                }

                "TYPE" -> {
                    if (arg.isBlank()) {
                        return CommandResult.Error("App Agent had empty text to type.", id)
                    }
                    val res = accessibilityBridge.typeTextIntoEditableNode(arg)
                    if (res.isFailure) {
                        return CommandResult.Error("App Agent stopped: ${res.exceptionOrNull()?.message ?: "couldn't type text"}", id)
                    }
                    stepsTaken.add("Typed \"$arg\"")
                    delay(650L)
                }

                "SCROLL" -> {
                    val dir = if (arg.equals("up", ignoreCase = true)) "up" else "down"
                    accessibilityBridge.scroll(dir)
                    stepsTaken.add("Scrolled $dir")
                    delay(700L)
                }

                "BACK" -> {
                    accessibilityBridge.performGlobal("back")
                    stepsTaken.add("Pressed Back")
                    delay(650L)
                }

                else -> {
                    return CommandResult.Success(
                        spokenResponse = arg.ifBlank { "App Agent finished ${stepsTaken.size} steps." },
                        commandId = id
                    )
                }
            }
        }

        val summary = "App Agent completed ${stepsTaken.size} steps: ${stepsTaken.joinToString(", ")}."
        return CommandResult.Success(spokenResponse = summary, commandId = id)
    }

    private fun isRiskyTap(label: String): Boolean {
        val norm = label.lowercase()
        return riskyKeywords.any { norm.contains(it) }
    }

    companion object {
        private const val MAX_AGENT_STEPS = 5
    }
}
