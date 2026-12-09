package com.example.domain.engine

import com.example.core.security.LockScreenGuard
import com.example.data.local.FridayPreferencesRepository
import com.example.data.local.MessageRole
import com.example.data.repository.FridayHistoryRepository
import com.example.domain.command.CommandMatch
import com.example.domain.command.CommandResult
import javax.inject.Inject
import javax.inject.Singleton

data class ExecutionOutcome(
    val spokenResponse: String,
    val displayResponse: String,
    val isError: Boolean = false,
    val pendingConfirmation: CommandResult.NeedsConfirmation? = null,
    val navigateToRoute: String? = null
)

/**
 * Executes routed command plans step-by-step, logs execution telemetry to Room history,
 * and surfaces friendly confirmation prompts or error recovery hints.
 */
@Singleton
class ActionExecutor @Inject constructor(
    private val historyRepository: FridayHistoryRepository,
    private val preferencesRepository: FridayPreferencesRepository,
    private val lockScreenGuard: LockScreenGuard
) {
    suspend fun executeSteps(
        steps: List<CommandMatch>,
        source: String
    ): ExecutionOutcome {
        val settings = preferencesRepository.getCurrentSettings()
        val spokenParts = mutableListOf<String>()
        var lastRoute: String? = null
        var anyError = false

        for (step in steps) {
            val blockedReason = lockScreenGuard.checkBlockedReason(
                commandId = step.command.id,
                displayName = step.command.displayName,
                userName = settings.userName
            )
            val result = if (blockedReason != null) {
                CommandResult.Error(spokenResponse = blockedReason, commandId = step.command.id)
            } else try {
                step.command.execute(step.params, settings.userName)
            } catch (e: Exception) {
                CommandResult.Error(
                    spokenResponse = "Something went wrong running ${step.command.displayName}: ${e.localizedMessage ?: "unexpected error"}",
                    commandId = step.command.id
                )
            }

            when (result) {
                is CommandResult.Success -> {
                    spokenParts.add(result.spokenResponse)
                    if (result.navigateToRoute != null) lastRoute = result.navigateToRoute
                    historyRepository.recordMessage(
                        role = MessageRole.FRIDAY,
                        text = result.displayResponse,
                        commandId = result.commandId,
                        source = source,
                        parsedSummary = step.summary,
                        isError = false
                    )
                }

                is CommandResult.NeedsConfirmation -> {
                    historyRepository.recordMessage(
                        role = MessageRole.FRIDAY,
                        text = result.spokenPrompt,
                        commandId = result.commandId,
                        source = source,
                        parsedSummary = "Awaiting confirmation: ${result.title}",
                        isError = false
                    )
                    return ExecutionOutcome(
                        spokenResponse = result.spokenPrompt,
                        displayResponse = result.spokenPrompt,
                        isError = false,
                        pendingConfirmation = result
                    )
                }

                is CommandResult.PermissionRequired -> {
                    anyError = true
                    spokenParts.add(result.spokenResponse)
                    historyRepository.recordMessage(
                        role = MessageRole.FRIDAY,
                        text = result.spokenResponse,
                        commandId = result.commandId,
                        source = source,
                        parsedSummary = "Missing permission: ${result.permission}",
                        isError = true
                    )
                }

                is CommandResult.Error -> {
                    anyError = true
                    spokenParts.add(result.spokenResponse)
                    historyRepository.recordMessage(
                        role = MessageRole.FRIDAY,
                        text = result.spokenResponse,
                        commandId = result.commandId,
                        source = source,
                        parsedSummary = step.summary,
                        isError = true
                    )
                }
            }
        }

        val combined = spokenParts.joinToString(" ").ifBlank { "Done, ${settings.userName}." }
        return ExecutionOutcome(
            spokenResponse = combined,
            displayResponse = combined,
            isError = anyError,
            navigateToRoute = lastRoute
        )
    }

    suspend fun executeConfirmedAction(
        confirmation: CommandResult.NeedsConfirmation
    ): ExecutionOutcome {
        val result = try {
            confirmation.onConfirm()
        } catch (e: Exception) {
            CommandResult.Error("Couldn't complete that action: ${e.localizedMessage}", confirmation.commandId)
        }

        return when (result) {
            is CommandResult.Success -> {
                historyRepository.recordMessage(
                    role = MessageRole.FRIDAY,
                    text = result.displayResponse,
                    commandId = result.commandId,
                    source = "OFFLINE",
                    parsedSummary = "Confirmed: ${confirmation.title}",
                    isError = false
                )
                ExecutionOutcome(
                    spokenResponse = result.spokenResponse,
                    displayResponse = result.displayResponse,
                    navigateToRoute = result.navigateToRoute
                )
            }
            is CommandResult.PermissionRequired -> {
                historyRepository.recordMessage(
                    role = MessageRole.FRIDAY,
                    text = result.spokenResponse,
                    commandId = result.commandId,
                    source = "OFFLINE",
                    isError = true
                )
                ExecutionOutcome(result.spokenResponse, result.spokenResponse, isError = true)
            }
            is CommandResult.Error -> {
                historyRepository.recordMessage(
                    role = MessageRole.FRIDAY,
                    text = result.spokenResponse,
                    commandId = result.commandId,
                    source = "OFFLINE",
                    isError = true
                )
                ExecutionOutcome(result.spokenResponse, result.spokenResponse, isError = true)
            }
            is CommandResult.NeedsConfirmation -> {
                ExecutionOutcome(
                    spokenResponse = result.spokenPrompt,
                    displayResponse = result.spokenPrompt,
                    pendingConfirmation = result
                )
            }
        }
    }
}
