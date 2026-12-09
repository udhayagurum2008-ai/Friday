package com.example.core.ai

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.example.core.security.LockScreenGuard
import com.example.data.local.AssistantLanguage
import com.example.data.local.FridayPreferencesRepository
import com.example.data.repository.FridayMemoryRepository
import com.example.domain.command.CommandRegistry
import com.example.domain.command.CommandResult
import com.example.domain.command.ToolDescriptor
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.FunctionCallPart
import com.google.firebase.ai.type.FunctionDeclaration
import com.google.firebase.ai.type.FunctionResponsePart
import com.google.firebase.ai.type.GenerateContentResponse
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "FridayGeminiBrain"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val MAX_TOOL_ROUNDS = 4
private const val MAX_HISTORY_ENTRIES = 12

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

sealed class GeminiTurnResult {
    data class Answer(
        val spokenResponse: String,
        val displayResponse: String = spokenResponse,
        val executedTools: List<String> = emptyList(),
        val navigateToRoute: String? = null,
        val isOfflineFallback: Boolean = false
    ) : GeminiTurnResult()

    data class NeedsConfirmation(
        val confirmation: CommandResult.NeedsConfirmation,
        val priorCompletedSummary: String = "",
        val executedTools: List<String> = emptyList()
    ) : GeminiTurnResult()

    data class Error(
        val message: String,
        val executedTools: List<String> = emptyList()
    ) : GeminiTurnResult()
}

/**
 * FRIDAY's cloud reasoning & multi-step tool-calling brain powered by Firebase AI Logic.
 *
 * - Automatically derives Gemini [FunctionDeclaration] tools from [CommandRegistry].
 * - Supports multi-step function calling chains (e.g., "open Spotify, play Arijit Singh and set volume to 60").
 * - Pauses safely whenever a tool requires user confirmation (calls, SMS/WhatsApp, replies, memory wipe).
 * - Uses gemini-4-hydrogen (ThinkingLevel.LOW) with split-timeout failover to gemini-3.5-flash-lite (ThinkingLevel.MINIMAL).
 */
@Singleton
class FridayGeminiBrain @Inject constructor(
    @ApplicationContext private val context: Context,
    private val commandRegistry: CommandRegistry,
    private val memoryRepository: FridayMemoryRepository,
    private val lockScreenGuard: LockScreenGuard,
    private val preferencesRepository: FridayPreferencesRepository
) {
    private val sessionHistory = mutableListOf<Content>()

    private val functionTools: List<Tool> by lazy {
        val declarations = commandRegistry.getToolDescriptors().map { descriptor ->
            toFunctionDeclaration(descriptor)
        }
        listOf(Tool.functionDeclarations(declarations))
    }

    private val baseSystemInstruction: Content by lazy {
        content {
            text(
                """
                You are FRIDAY, a sharp, calm, confident, slightly witty native Android voice assistant built to control the user's phone hands-free.
                Rules:
                1. Speak in crisp, natural 1-2 sentence replies suited for Text-to-Speech (no markdown bullets, no asterisks, no emojis).
                2. When the user asks to perform phone actions (apps, music, calls, SMS/WhatsApp, notifications, alarms, timers, reminders, calendar, weather, navigation, flashlight, volume, memory), ALWAYS call the appropriate tool(s).
                3. For multi-step requests (e.g., "open Spotify, play Arijit Singh and set volume to 60"), you may invoke multiple tools in parallel or sequentially until every step is done.
                4. Never fabricate tool execution — only confirm an action after its tool response confirms success.
                5. If a tool returns status "permission_required" or "error", explain briefly and helpfully what the user needs to do.
                6. For general knowledge, math, conversions, translations, or explanations that don't need a phone tool, answer directly and concisely.
                """.trimIndent()
            )
        }
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                temperature = 0.4f
                maxOutputTokens = 1024
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = baseSystemInstruction,
            tools = functionTools
        )

    private val primaryModel by lazy {
        // gemini-4-hydrogen defaults to HIGH and rejects MINIMAL with HTTP 400; LOW keeps voice latency fast.
        createModel(modelName = PRIMARY_MODEL, level = ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel(modelName = FALLBACK_MODEL, level = ThinkingLevel.MINIMAL)
    }

    fun isOnline(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
    }

    fun clearSession() {
        sessionHistory.clear()
    }

    suspend fun process(userInput: String, userName: String): GeminiTurnResult {
        val settings = preferencesRepository.getCurrentSettings()
        if (settings.localOnlyPrivacyMode) {
            return GeminiTurnResult.Answer(
                spokenResponse = "Local-Only Privacy Mode is on, $userName, so I kept that off the cloud. Offline commands still work instantly, or disable Local-Only Mode in Privacy Dashboard for Gemini.",
                isOfflineFallback = true
            )
        }
        if (!isOnline()) {
            return GeminiTurnResult.Answer(
                spokenResponse = "You're offline right now, $userName, so I can't reach Gemini for that. I can still open apps, toggle flashlight, adjust volume, set alarms or timers, check battery, and recall saved memories offline.",
                isOfflineFallback = true
            )
        }

        val nowStr = SimpleDateFormat("EEEE, MMM d, yyyy 'at' h:mm a", Locale.US).format(Date())
        val savedMemories = runCatching { memoryRepository.getAllMemories().take(12) }.getOrDefault(emptyList())
        val memoryContext = if (savedMemories.isNotEmpty()) {
            savedMemories.joinToString("; ") { it.fact }
        } else {
            "None saved yet"
        }

        val languageRule = languageDirective(settings.assistantLanguage)

        val contextualPrompt = buildString {
            append("[Context: user=$userName | now=$nowStr | $languageRule | personal_memory=$memoryContext]\n")
            append("User said: ")
            append(userInput)
        }

        val executedTools = mutableListOf<String>()
        val completedStepSummaries = mutableListOf<String>()
        var navigateRoute: String? = null

        val workingHistory = sessionHistory.toMutableList()
        val firstUserContent = content("user") { text(contextualPrompt) }
        workingHistory.add(firstUserContent)

        return try {
            var response = generateWithFallback(workingHistory)
            var rounds = 0

            while (response.functionCalls.isNotEmpty() && rounds < MAX_TOOL_ROUNDS) {
                rounds++
                // Append the model's function-call turn to working history
                response.candidates.firstOrNull()?.content?.let { modelTurn ->
                    workingHistory.add(modelTurn)
                }

                val functionResponses = mutableListOf<FunctionResponsePart>()

                for (call in response.functionCalls) {
                    val toolOutcome = executeToolCall(call, userName)
                    executedTools.add(call.name)

                    when (toolOutcome) {
                        is CommandResult.NeedsConfirmation -> {
                            // Pause multi-step chain immediately and surface confirmation card + read-back
                            val priorSummary = completedStepSummaries.joinToString(" ")
                            return GeminiTurnResult.NeedsConfirmation(
                                confirmation = toolOutcome,
                                priorCompletedSummary = priorSummary,
                                executedTools = executedTools.toList()
                            )
                        }

                        is CommandResult.Success -> {
                            completedStepSummaries.add(toolOutcome.spokenResponse)
                            if (toolOutcome.navigateToRoute != null) {
                                navigateRoute = toolOutcome.navigateToRoute
                            }
                            functionResponses.add(
                                FunctionResponsePart(
                                    name = call.name,
                                    response = JsonObject(
                                        mapOf(
                                            "status" to JsonPrimitive("success"),
                                            "result" to JsonPrimitive(toolOutcome.spokenResponse)
                                        )
                                    )
                                )
                            )
                        }

                        is CommandResult.PermissionRequired -> {
                            functionResponses.add(
                                FunctionResponsePart(
                                    name = call.name,
                                    response = JsonObject(
                                        mapOf(
                                            "status" to JsonPrimitive("permission_required"),
                                            "permission" to JsonPrimitive(toolOutcome.permission),
                                            "message" to JsonPrimitive(toolOutcome.spokenResponse)
                                        )
                                    )
                                )
                            )
                        }

                        is CommandResult.Error -> {
                            functionResponses.add(
                                FunctionResponsePart(
                                    name = call.name,
                                    response = JsonObject(
                                        mapOf(
                                            "status" to JsonPrimitive("error"),
                                            "message" to JsonPrimitive(toolOutcome.spokenResponse)
                                        )
                                    )
                                )
                            )
                        }
                    }
                }

                val functionTurn = content("function") {
                    functionResponses.forEach { part(it) }
                }
                workingHistory.add(functionTurn)

                response = generateWithFallback(workingHistory)
            }

            val finalText = cleanSpeechText(response.text.orEmpty())
                .ifBlank { completedStepSummaries.joinToString(" ") }
                .ifBlank { "Done, $userName." }

            // Persist compact text-only turn in rolling session history for follow-ups
            appendCompactHistory(userInput, finalText)

            GeminiTurnResult.Answer(
                spokenResponse = finalText,
                displayResponse = finalText,
                executedTools = executedTools.toList(),
                navigateToRoute = navigateRoute
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Gemini timed out after primary + fallback attempts", e)
            val partial = completedStepSummaries.joinToString(" ")
            val msg = if (partial.isNotBlank()) {
                "$partial Gemini took too long to summarize the rest."
            } else {
                "Gemini took too long to respond, $userName. Please try again."
            }
            GeminiTurnResult.Error(msg, executedTools.toList())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini AI inference failed", e)
            val reason = e.localizedMessage?.take(160) ?: "AI service error"
            GeminiTurnResult.Error(
                message = "I hit an AI error: $reason",
                executedTools = executedTools.toList()
            )
        }
    }

    private suspend fun executeToolCall(
        call: FunctionCallPart,
        userName: String
    ): CommandResult {
        val command = commandRegistry.getByToolName(call.name)
            ?: return CommandResult.Error("No local command registered for tool '${call.name}'.", call.name)

        val blockedReason = lockScreenGuard.checkBlockedReason(command.id, command.displayName, userName)
        if (blockedReason != null) {
            return CommandResult.Error(blockedReason, command.id)
        }

        val stringParams = buildMap {
            for ((key, value) in call.args) {
                val extracted = extractArgString(value)
                if (extracted != null) {
                    put(key, extracted)
                }
            }
        }

        Log.d(TAG, "Executing Gemini tool '${call.name}' -> ${command.id} with params=$stringParams")
        return try {
            command.execute(stringParams, userName)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Tool ${call.name} threw exception", e)
            CommandResult.Error(
                spokenResponse = "Tool ${call.name} failed: ${e.localizedMessage ?: "unexpected error"}",
                commandId = command.id
            )
        }
    }

    private fun extractArgString(element: JsonElement): String? {
        return when (element) {
            is JsonPrimitive -> element.contentOrNull
            else -> element.toString()
        }
    }

    private suspend fun generateWithFallback(history: List<Content>): GenerateContentResponse {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) {
                primaryModel.generateContent(history)
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model ($PRIMARY_MODEL) timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back to $FALLBACK_MODEL", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model ($PRIMARY_MODEL) hit transient failure; falling back to $FALLBACK_MODEL", e)
        }

        return withTimeout(FALLBACK_TIMEOUT_MS) {
            fallbackModel.generateContent(history)
        }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    suspend fun analyzeImage(
        bitmap: android.graphics.Bitmap,
        question: String,
        userName: String
    ): Result<String> {
        if (!isOnline()) {
            return Result.failure(IllegalStateException("You're offline right now, $userName, so I can't send the screenshot to Gemini Vision."))
        }
        val promptText = buildString {
            append("You are FRIDAY, a concise voice assistant for $userName. ")
            append("Look closely at this phone screen image and answer in 2-3 clear spoken sentences with no markdown bullets or asterisks. ")
            append("User request: ")
            append(question.ifBlank { "Summarize and explain what is currently on this screen." })
        }
        val visionContent = content("user") {
            image(bitmap)
            text(promptText)
        }
        return try {
            val response = generateWithFallback(listOf(visionContent))
            val text = cleanSpeechText(response.text.orEmpty())
            if (text.isNotBlank()) Result.success(text)
            else Result.failure(IllegalStateException("Gemini Vision returned an empty response."))
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Gemini Vision timed out after failover", e)
            Result.failure(IllegalStateException("Screen analysis timed out, $userName. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini Vision failed", e)
            Result.failure(e)
        }
    }

    suspend fun summarizeScreenText(
        screenText: String,
        question: String,
        userName: String
    ): Result<String> {
        if (!isOnline()) {
            return Result.failure(IllegalStateException("Offline — reading screen text directly instead."))
        }
        val prompt = content("user") {
            text(
                "You are FRIDAY speaking to $userName. Answer in 2-3 crisp spoken sentences without markdown. " +
                    "Request: ${question.ifBlank { "Summarize what is on this screen." }}\n\nScreen text:\n${screenText.take(3500)}"
            )
        }
        return try {
            val response = generateWithFallback(listOf(prompt))
            val text = cleanSpeechText(response.text.orEmpty())
            if (text.isNotBlank()) Result.success(text)
            else Result.failure(IllegalStateException("Model returned an empty summary."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Screen text summary failed", e)
            Result.failure(e)
        }
    }

    /**
     * Real-time streaming conversational turn for FRIDAY Live Conversation mode.
     * Uses generateContentStream() with split-timeout failover (gemini-4-hydrogen -> gemini-3.5-flash-lite)
     * and preserves cooperative CancellationException so user mid-sentence barge-in cancels instantly.
     */
    suspend fun streamLiveConversation(
        userInput: String,
        userName: String,
        onPartialText: (String) -> Unit
    ): Result<String> {
        val settings = preferencesRepository.getCurrentSettings()
        if (settings.localOnlyPrivacyMode) {
            return Result.failure(IllegalStateException("Local-Only Privacy Mode is on. Disable it in Privacy Dashboard to use Gemini Live."))
        }
        if (!isOnline()) {
            return Result.failure(IllegalStateException("Live Conversation requires internet, $userName. Offline commands still work on the Home screen."))
        }
        val langRule = languageDirective(settings.assistantLanguage)
        val liveSystemPrompt = content("user") {
            text(
                "You are in FRIDAY Live Voice Conversation mode with $userName. $langRule " +
                    "Respond naturally like a sharp human co-pilot in 1-2 short, conversational sentences with no markdown or emojis. " +
                    "$userName just said: $userInput"
            )
        }
        val workingHistory = sessionHistory.toMutableList()
        workingHistory.add(liveSystemPrompt)

        return try {
            val streamed = streamWithFallback(workingHistory, onPartialText)
            val cleaned = cleanSpeechText(streamed)
            if (cleaned.isNotBlank()) {
                appendCompactHistory(userInput, cleaned)
                Result.success(cleaned)
            } else {
                Result.failure(IllegalStateException("Empty live response."))
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Live streaming timed out", e)
            Result.failure(IllegalStateException("Connection timed out, $userName. Try saying that again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Live streaming failed", e)
            Result.failure(e)
        }
    }

    private suspend fun streamWithFallback(
        history: List<Content>,
        onPartialText: (String) -> Unit
    ): String {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) {
                val sb = StringBuilder()
                primaryModel.generateContentStream(history).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        sb.append(delta)
                        onPartialText(cleanSpeechText(sb.toString()))
                    }
                }
                sb.toString()
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Live stream primary timed out; falling back to $FALLBACK_MODEL", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Live stream primary transient error; falling back to $FALLBACK_MODEL", e)
        }

        return withTimeout(FALLBACK_TIMEOUT_MS) {
            val sb = StringBuilder()
            fallbackModel.generateContentStream(history).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    sb.append(delta)
                    onPartialText(cleanSpeechText(sb.toString()))
                }
            }
            sb.toString()
        }
    }

    private fun toFunctionDeclaration(descriptor: ToolDescriptor): FunctionDeclaration {
        val parameters = descriptor.parameters.associate { spec ->
            val schema = when (spec.type.lowercase()) {
                "integer", "int" -> Schema.integer(description = spec.description)
                "number", "double", "float" -> Schema.double(description = spec.description)
                "boolean", "bool" -> Schema.boolean(description = spec.description)
                else -> Schema.string(description = spec.description)
            }
            spec.name to schema
        }
        val optionalParameters = descriptor.parameters
            .filter { !it.required }
            .map { it.name }

        return FunctionDeclaration(
            name = descriptor.name,
            description = descriptor.description,
            parameters = parameters,
            optionalParameters = optionalParameters
        )
    }

    private fun appendCompactHistory(userText: String, assistantText: String) {
        sessionHistory.add(content("user") { text(userText) })
        sessionHistory.add(content("model") { text(assistantText) })
        while (sessionHistory.size > MAX_HISTORY_ENTRIES) {
            sessionHistory.removeAt(0)
        }
    }

    /**
     * Experimental App Agent planner: inspects the live accessibility screen snapshot and returns
     * ONE single-line structured UI directive:
     *   TAP|<visible button text>
     *   TYPE|<text to type>
     *   SCROLL|<down|up>
     *   BACK|
     *   DONE|<short summary for user>
     *   CONFIRM|<dangerous action description before tapping pay/buy/delete/send>
     */
    suspend fun planNextAppAgentAction(
        goal: String,
        screenSnapshot: String,
        stepHistory: List<String>,
        userName: String
    ): Result<String> {
        val settings = preferencesRepository.getCurrentSettings()
        if (settings.localOnlyPrivacyMode) {
            return Result.failure(IllegalStateException("Local-Only Privacy Mode blocks cloud App Agent."))
        }
        if (!isOnline()) {
            return Result.failure(IllegalStateException("App Agent needs internet to plan UI steps, $userName."))
        }
        val prompt = content("user") {
            text(
                """
                You are FRIDAY's Android App Agent controlling a phone via Accessibility for $userName.
                Goal: $goal
                Steps already taken: ${if (stepHistory.isEmpty()) "None" else stepHistory.joinToString(" -> ")}
                Current visible screen elements:
                ${screenSnapshot.take(3200)}

                Reply with EXACTLY ONE line in one of these formats (no markdown, no explanation):
                TAP|<exact visible label to tap>
                TYPE|<text to enter into focused or visible search/input field>
                SCROLL|<down or up>
                BACK|
                CONFIRM|<describe risky purchase/send/delete button to ask user before tapping>
                DONE|<short 1-sentence summary telling $userName what was completed or if manual input is needed>
                """.trimIndent()
            )
        }
        return try {
            val response = generateWithFallback(listOf(prompt))
            val line = response.text.orEmpty()
                .lineSequence()
                .map { it.trim() }
                .firstOrNull { it.contains("|") }
                ?: "DONE|${cleanSpeechText(response.text.orEmpty()).ifBlank { "I finished checking the screen." }}"
            Result.success(line)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun languageDirective(language: AssistantLanguage): String = when (language) {
        AssistantLanguage.ENGLISH_IN -> "language=English (India)"
        AssistantLanguage.TAMIL -> "language=Tamil (reply in natural spoken Tamil script)"
        AssistantLanguage.HINDI -> "language=Hindi (reply in natural spoken Hindi Devanagari)"
        AssistantLanguage.MIXED_INDIAN -> "language=Mixed Indian English/Tanglish/Hinglish (mirror the user's language mix naturally)"
    }

    private fun cleanSpeechText(raw: String): String {
        return raw
            .replace("**", "")
            .replace("__", "")
            .replace("`", "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
