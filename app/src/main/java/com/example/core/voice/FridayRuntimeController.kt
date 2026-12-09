package com.example.core.voice

import android.content.Context
import android.speech.SpeechRecognizer
import android.util.Log
import com.example.core.ai.FridayGeminiBrain
import com.example.core.ai.GeminiTurnResult
import com.example.core.diagnostics.FridayTelemetryStore
import com.example.data.local.FridayPreferencesRepository
import com.example.data.local.MessageRole
import com.example.data.repository.FridayHistoryRepository
import com.example.domain.command.CommandResult
import com.example.domain.engine.ActionExecutor
import com.example.domain.engine.CommandRouter
import com.example.domain.engine.ExecutionOutcome
import com.example.domain.engine.RoutedActionPlan
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "FridayRuntimeController"

@Singleton
class FridayRuntimeController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferencesRepository: FridayPreferencesRepository,
    private val historyRepository: FridayHistoryRepository,
    private val wakeWordCoordinator: WakeWordCoordinator,
    private val sttManager: FridaySttManager,
    private val ttsManager: FridayTtsManager,
    private val chimePlayer: ChimePlayer,
    private val commandRouter: CommandRouter,
    private val actionExecutor: ActionExecutor,
    private val geminiBrain: FridayGeminiBrain,
    private val telemetryStore: FridayTelemetryStore
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _assistantState = MutableStateFlow(FridayState.IDLE)
    val assistantState: StateFlow<FridayState> = _assistantState.asStateFlow()

    private val _liveTranscript = MutableStateFlow("")
    val liveTranscript: StateFlow<String> = _liveTranscript.asStateFlow()

    private val _lastFridayReply = MutableStateFlow("")
    val lastFridayReply: StateFlow<String> = _lastFridayReply.asStateFlow()

    private val _orbAmplitude = MutableStateFlow(0f)
    val orbAmplitude: StateFlow<Float> = _orbAmplitude.asStateFlow()

    private val _serviceRunning = MutableStateFlow(false)
    val serviceRunning: StateFlow<Boolean> = _serviceRunning.asStateFlow()

    private val _pendingConfirmationUi = MutableStateFlow<PendingConfirmationUi?>(null)
    val pendingConfirmationUi: StateFlow<PendingConfirmationUi?> = _pendingConfirmationUi.asStateFlow()

    private val _navigationEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val navigationEvents: SharedFlow<String> = _navigationEvents.asSharedFlow()

    // Phase 4: Live Conversation Mode state
    private val _isLiveMode = MutableStateFlow(false)
    val isLiveMode: StateFlow<Boolean> = _isLiveMode.asStateFlow()

    private val _liveStreamingText = MutableStateFlow("")
    val liveStreamingText: StateFlow<String> = _liveStreamingText.asStateFlow()

    private val _liveTurnCount = MutableStateFlow(0)
    val liveTurnCount: StateFlow<Int> = _liveTurnCount.asStateFlow()

    val wakeEngineStatus: StateFlow<WakeEngineStatus> = wakeWordCoordinator.status
    val availableVoices: StateFlow<List<TtsVoiceOption>> = ttsManager.availableVoices

    private var activeConfirmation: CommandResult.NeedsConfirmation? = null
    private var confirmationCounter = 0L
    private var activeLiveJob: Job? = null
    private var inFollowUpTurn = false

    init {
        // Combine real-time audio amplitude from whichever engine is active
        scope.launch {
            combine(
                sttManager.rmsNormalized,
                wakeWordCoordinator.voskAmplitude,
                wakeWordCoordinator.sttAmplitude,
                ttsManager.isSpeaking
            ) { sttRms, voskAmp, wakeSttAmp, speaking ->
                when {
                    sttManager.isListening.value -> sttRms
                    speaking -> 0.52f
                    else -> maxOf(voskAmp, wakeSttAmp)
                }
            }.collect { amp ->
                _orbAmplitude.value = amp
            }
        }

        scope.launch {
            sttManager.partialText.collect { partial ->
                if (partial.isNotBlank()) {
                    _liveTranscript.value = partial
                }
            }
        }
    }

    fun onServiceStarted() {
        _serviceRunning.value = true
        scope.launch {
            val settings = preferencesRepository.getCurrentSettings()
            if (settings.wakeWordEnabled) {
                resumeWakeWordListening()
            } else {
                _assistantState.value = FridayState.IDLE
            }
        }
    }

    fun onServiceStopped() {
        _serviceRunning.value = false
        wakeWordCoordinator.stop()
        sttManager.stopListening()
        if (_assistantState.value == FridayState.STANDBY_WAKE ||
            _assistantState.value == FridayState.PAUSED_LOW_BATTERY ||
            _assistantState.value == FridayState.PAUSED_IN_CALL ||
            _assistantState.value == FridayState.PAUSED_MIC_BUSY
        ) {
            _assistantState.value = FridayState.IDLE
        }
    }

    fun resumeWakeWordListening() {
        scope.launch {
            if (!_serviceRunning.value) {
                _assistantState.value = FridayState.IDLE
                return@launch
            }
            val settings = preferencesRepository.getCurrentSettings()
            if (!settings.wakeWordEnabled) {
                wakeWordCoordinator.stop()
                _assistantState.value = FridayState.IDLE
                return@launch
            }

            val pauseReason = wakeWordCoordinator.checkEnvironmentPauseReason(settings)
            if (pauseReason != null) {
                wakeWordCoordinator.stop()
                _assistantState.value = pauseReason.first
                return@launch
            }

            val started = wakeWordCoordinator.start(
                settings = settings,
                onWakeDetected = { matchedPhrase, trailingCommand ->
                    handleWakeDetected(matchedPhrase, trailingCommand)
                },
                onError = { err ->
                    Log.w(TAG, "Wake engine reported error: $err")
                    _assistantState.value = FridayState.ERROR
                    _lastFridayReply.value = err
                }
            )
            if (started) {
                _assistantState.value = FridayState.STANDBY_WAKE
            }
        }
    }

    private fun handleWakeDetected(matchedPhrase: String, trailingCommand: String?) {
        scope.launch {
            val settings = preferencesRepository.getCurrentSettings()
            telemetryStore.record("WAKE", "Detected \"$matchedPhrase\"${if (!trailingCommand.isNullOrBlank()) " + \"$trailingCommand\"" else ""}")
            ttsManager.stop()
            if (!settings.whisperModeEnabled) chimePlayer.playWakeChime()
            _liveTranscript.value = matchedPhrase.replaceFirstChar { it.uppercase() }

            if (!trailingCommand.isNullOrBlank()) {
                _liveTranscript.value = trailingCommand
                processUserInput(trailingCommand, speakResult = true)
            } else {
                delay(180L)
                startCommandCapture()
            }
        }
    }

    fun onOrbTapped() {
        when (_assistantState.value) {
            FridayState.SPEAKING -> interruptSpeech()
            FridayState.LISTENING_COMMAND -> {
                sttManager.stopListening()
                chimePlayer.playCancelChime()
                returnToStandbyOrIdle()
            }
            else -> startManualListening()
        }
    }

    fun startManualListening() {
        scope.launch {
            val settings = preferencesRepository.getCurrentSettings()
            ttsManager.stop()
            wakeWordCoordinator.stop()
            if (!settings.whisperModeEnabled) chimePlayer.playWakeChime()
            delay(160L)
            startCommandCapture()
        }
    }

    fun interruptSpeech() {
        ttsManager.stop()
        chimePlayer.playCancelChime()
        returnToStandbyOrIdle()
    }

    fun startLiveMode() {
        scope.launch {
            activeLiveJob?.cancel()
            ttsManager.stop()
            wakeWordCoordinator.stop()
            clearPendingConfirmation()
            _isLiveMode.value = true
            _liveTurnCount.value = 0
            val name = preferencesRepository.getCurrentSettings().userName
            _liveStreamingText.value = "I'm here, $name. Talk freely — tap anytime to interrupt me."
            _assistantState.value = FridayState.SPEAKING
            ttsManager.speak("Live mode on, $name. I'm listening.") {
                scope.launch {
                    if (_isLiveMode.value) startLiveListeningTurn()
                }
            }
        }
    }

    fun interruptLiveAndListen() {
        if (!_isLiveMode.value) return
        activeLiveJob?.cancel()
        activeLiveJob = null
        ttsManager.stop()
        sttManager.stopListening()
        chimePlayer.playWakeChime()
        scope.launch {
            delay(120L)
            if (_isLiveMode.value) startLiveListeningTurn()
        }
    }

    fun stopLiveMode() {
        _isLiveMode.value = false
        activeLiveJob?.cancel()
        activeLiveJob = null
        sttManager.stopListening()
        ttsManager.stop()
        _liveStreamingText.value = ""
        returnToStandbyOrIdle()
    }

    private fun startLiveListeningTurn() {
        if (!_isLiveMode.value) return
        _assistantState.value = FridayState.LISTENING_COMMAND
        _liveTranscript.value = ""

        scope.launch {
            val langTag = preferencesRepository.getCurrentSettings().assistantLanguage.localeTag
            sttManager.startListening(
                languageTag = langTag,
                onResult = { transcript ->
                if (!_isLiveMode.value) return@startListening
                val norm = transcript.lowercase().trim()
                if (norm in setOf("stop live", "end live", "end conversation", "bye", "goodbye", "exit live")) {
                    stopLiveMode()
                    return@startListening
                }
                _liveTranscript.value = transcript
                _liveTurnCount.value += 1
                activeLiveJob?.cancel()
                activeLiveJob = scope.launch {
                    _assistantState.value = FridayState.PROCESSING
                    _liveStreamingText.value = ""
                    val userName = preferencesRepository.getCurrentSettings().userName
                    historyRepository.recordMessage(MessageRole.USER, transcript, source = "LIVE")

                    val res = geminiBrain.streamLiveConversation(
                        userInput = transcript,
                        userName = userName,
                        onPartialText = { partial ->
                            if (_isLiveMode.value) _liveStreamingText.value = partial
                        }
                    )

                    if (!_isLiveMode.value) return@launch
                    val spoken = res.getOrElse { it.localizedMessage ?: "Couldn't reach Gemini right now." }
                    _liveStreamingText.value = spoken
                    historyRepository.recordMessage(
                        role = MessageRole.FRIDAY,
                        text = spoken,
                        commandId = "live_voice",
                        source = "GEMINI",
                        isError = res.isFailure
                    )
                    _assistantState.value = FridayState.SPEAKING
                    ttsManager.speak(spoken) {
                        scope.launch {
                            if (_isLiveMode.value) {
                                delay(220L)
                                startLiveListeningTurn()
                            }
                        }
                    }
                }
            },
            onError = { code, _ ->
                if (!_isLiveMode.value) return@startListening
                if (code == SpeechRecognizer.ERROR_NO_MATCH || code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                    // Gently stay in Live standby until user taps orb or speaks
                    _assistantState.value = FridayState.IDLE
                } else {
                    scope.launch {
                        delay(600L)
                        if (_isLiveMode.value) startLiveListeningTurn()
                    }
                }
            }
        )
        }
    }

    private fun startCommandCapture(isFollowUp: Boolean = false) {
        inFollowUpTurn = isFollowUp
        _assistantState.value = FridayState.LISTENING_COMMAND
        _liveTranscript.value = ""

        scope.launch {
            val langTag = preferencesRepository.getCurrentSettings().assistantLanguage.localeTag
            sttManager.startListening(
                languageTag = langTag,
                onResult = { transcript ->
                    inFollowUpTurn = false
                    _liveTranscript.value = transcript
                    telemetryStore.record("STT", "Heard \"$transcript\" (${langTag}${if (sttManager.lastTurnWasWhisper.value) ", whisper" else ""})")
                    scope.launch {
                        processUserInput(transcript, speakResult = true)
                    }
                },
            onError = { code, message ->
                val wasFollowUp = inFollowUpTurn
                inFollowUpTurn = false
                if (code == SpeechRecognizer.ERROR_NO_MATCH || code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                    _liveTranscript.value = ""
                    if (activeConfirmation != null) {
                        _assistantState.value = FridayState.AWAITING_CONFIRMATION
                    } else {
                        returnToStandbyOrIdle()
                    }
                } else if (wasFollowUp) {
                    returnToStandbyOrIdle()
                } else {
                    _lastFridayReply.value = message
                    _assistantState.value = FridayState.ERROR
                    scope.launch {
                        delay(2000L)
                        returnToStandbyOrIdle()
                    }
                }
            }
        )
        }
    }

    fun submitTypedCommand(text: String) {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return
        scope.launch {
            ttsManager.stop()
            wakeWordCoordinator.stop()
            _liveTranscript.value = cleaned
            processUserInput(cleaned, speakResult = true)
        }
    }

    fun confirmPendingFromUi() {
        val pending = activeConfirmation ?: return
        scope.launch {
            clearPendingConfirmation()
            _assistantState.value = FridayState.PROCESSING
            historyRepository.recordMessage(MessageRole.USER, "Yes", source = "TAP")
            val outcome = actionExecutor.executeConfirmedAction(pending)
            deliverOutcome(outcome, speakResult = true)
        }
    }

    fun cancelPendingFromUi() {
        if (activeConfirmation == null) return
        scope.launch {
            clearPendingConfirmation()
            chimePlayer.playCancelChime()
            val name = preferencesRepository.getCurrentSettings().userName
            val msg = "Cancelled, $name."
            historyRepository.recordMessage(MessageRole.FRIDAY, msg, source = "OFFLINE")
            speakAndFinish(msg, listenForConfirmation = false)
        }
    }

    fun testVoice(sampleText: String) {
        ttsManager.stop()
        _assistantState.value = FridayState.SPEAKING
        ttsManager.speak(sampleText) {
            scope.launch { returnToStandbyOrIdle() }
        }
    }

    private suspend fun processUserInput(rawInput: String, speakResult: Boolean) {
        val startedMs = System.currentTimeMillis()
        _assistantState.value = FridayState.PROCESSING
        historyRepository.recordMessage(MessageRole.USER, rawInput, source = "USER")

        val plan = commandRouter.route(
            rawInput = rawInput,
            awaitingConfirmation = activeConfirmation != null
        )

        when (plan) {
            is RoutedActionPlan.InterruptSpeech -> {
                telemetryStore.record("ROUTE", "InterruptSpeech", System.currentTimeMillis() - startedMs)
                clearPendingConfirmation()
                ttsManager.stop()
                chimePlayer.playCancelChime()
                returnToStandbyOrIdle()
            }

            is RoutedActionPlan.ConfirmPending -> {
                telemetryStore.record("ROUTE", "ConfirmPending", System.currentTimeMillis() - startedMs)
                val pending = activeConfirmation
                clearPendingConfirmation()
                if (pending != null) {
                    val outcome = actionExecutor.executeConfirmedAction(pending)
                    deliverOutcome(outcome, speakResult)
                } else {
                    returnToStandbyOrIdle()
                }
            }

            is RoutedActionPlan.CancelPending -> {
                telemetryStore.record("ROUTE", "CancelPending", System.currentTimeMillis() - startedMs)
                clearPendingConfirmation()
                chimePlayer.playCancelChime()
                val userName = preferencesRepository.getCurrentSettings().userName
                val msg = "Okay, cancelled, $userName."
                historyRepository.recordMessage(MessageRole.FRIDAY, msg, source = "OFFLINE")
                if (speakResult) {
                    speakAndFinish(msg, listenForConfirmation = false)
                } else {
                    _lastFridayReply.value = msg
                    returnToStandbyOrIdle()
                }
            }

            is RoutedActionPlan.ExecuteSteps -> {
                clearPendingConfirmation()
                val outcome = actionExecutor.executeSteps(plan.steps, plan.source)
                val stepIds = plan.steps.joinToString("+") { it.command.id }
                telemetryStore.record(
                    plan.source,
                    "Executed $stepIds",
                    latencyMs = System.currentTimeMillis() - startedMs,
                    isError = outcome.isError
                )
                deliverOutcome(outcome, speakResult)
            }

            is RoutedActionPlan.AskGemini -> {
                clearPendingConfirmation()
                val geminiResult = geminiBrain.process(plan.input, plan.userName)
                telemetryStore.record(
                    "GEMINI",
                    when (geminiResult) {
                        is GeminiTurnResult.Answer -> "Tools=[${geminiResult.executedTools.joinToString()}] offline=${geminiResult.isOfflineFallback}"
                        is GeminiTurnResult.NeedsConfirmation -> "Paused for confirmation: ${geminiResult.confirmation.title}"
                        is GeminiTurnResult.Error -> "Error: ${geminiResult.message.take(80)}"
                    },
                    latencyMs = System.currentTimeMillis() - startedMs,
                    isError = geminiResult is GeminiTurnResult.Error
                )
                when (geminiResult) {
                    is GeminiTurnResult.Answer -> {
                        val sourceTag = if (geminiResult.isOfflineFallback) "OFFLINE" else "GEMINI"
                        val toolSummary = if (geminiResult.executedTools.isNotEmpty()) {
                            "Tools: ${geminiResult.executedTools.joinToString(" -> ")}"
                        } else if (plan.isMultiStep) {
                            "Multi-step plan"
                        } else {
                            null
                        }
                        val commandIdTag = when {
                            geminiResult.isOfflineFallback -> "offline_notice"
                            geminiResult.executedTools.isNotEmpty() -> geminiResult.executedTools.joinToString("+")
                            else -> "gemini_answer"
                        }
                        historyRepository.recordMessage(
                            role = MessageRole.FRIDAY,
                            text = geminiResult.displayResponse,
                            commandId = commandIdTag,
                            source = sourceTag,
                            parsedSummary = toolSummary,
                            isError = false
                        )
                        deliverOutcome(
                            outcome = ExecutionOutcome(
                                spokenResponse = geminiResult.spokenResponse,
                                displayResponse = geminiResult.displayResponse,
                                isError = false,
                                navigateToRoute = geminiResult.navigateToRoute
                            ),
                            speakResult = speakResult
                        )
                    }

                    is GeminiTurnResult.NeedsConfirmation -> {
                        val combinedPrompt = buildString {
                            if (geminiResult.priorCompletedSummary.isNotBlank()) {
                                append(geminiResult.priorCompletedSummary)
                                append(" ")
                            }
                            append(geminiResult.confirmation.spokenPrompt)
                        }
                        historyRepository.recordMessage(
                            role = MessageRole.FRIDAY,
                            text = combinedPrompt,
                            commandId = geminiResult.confirmation.commandId,
                            source = "GEMINI",
                            parsedSummary = "Awaiting confirmation: ${geminiResult.confirmation.title}",
                            isError = false
                        )
                        deliverOutcome(
                            outcome = ExecutionOutcome(
                                spokenResponse = combinedPrompt,
                                displayResponse = combinedPrompt,
                                isError = false,
                                pendingConfirmation = geminiResult.confirmation
                            ),
                            speakResult = speakResult
                        )
                    }

                    is GeminiTurnResult.Error -> {
                        historyRepository.recordMessage(
                            role = MessageRole.FRIDAY,
                            text = geminiResult.message,
                            commandId = "gemini_error",
                            source = "GEMINI",
                            parsedSummary = if (geminiResult.executedTools.isNotEmpty()) {
                                "Partial tools: ${geminiResult.executedTools.joinToString(", ")}"
                            } else null,
                            isError = true
                        )
                        deliverOutcome(
                            outcome = ExecutionOutcome(
                                spokenResponse = geminiResult.message,
                                displayResponse = geminiResult.message,
                                isError = true
                            ),
                            speakResult = speakResult
                        )
                    }
                }
            }
        }
    }

    private fun deliverOutcome(outcome: ExecutionOutcome, speakResult: Boolean) {
        _lastFridayReply.value = outcome.displayResponse
        outcome.navigateToRoute?.let { route ->
            _navigationEvents.tryEmit(route)
        }

        val pending = outcome.pendingConfirmation
        if (pending != null) {
            activeConfirmation = pending
            confirmationCounter += 1L
            _pendingConfirmationUi.value = PendingConfirmationUi(
                id = confirmationCounter,
                title = pending.title,
                detail = pending.detail,
                confirmLabel = pending.confirmLabel
            )
            if (speakResult) {
                speakAndFinish(outcome.spokenResponse, listenForConfirmation = true)
            } else {
                _assistantState.value = FridayState.AWAITING_CONFIRMATION
            }
            return
        }

        if (!outcome.isError) {
            scope.launch {
                val whisper = preferencesRepository.getCurrentSettings().whisperModeEnabled || sttManager.lastTurnWasWhisper.value
                if (!whisper) chimePlayer.playSuccessChime()
            }
        }

        if (speakResult) {
            speakAndFinish(outcome.spokenResponse, listenForConfirmation = false)
        } else {
            returnToStandbyOrIdle()
        }
    }

    private fun speakAndFinish(text: String, listenForConfirmation: Boolean) {
        _lastFridayReply.value = text
        _assistantState.value = FridayState.SPEAKING
        val autoWhisper = sttManager.lastTurnWasWhisper.value
        ttsManager.speak(text, whisperOverride = autoWhisper) {
            scope.launch {
                if (_isLiveMode.value) return@launch
                if (listenForConfirmation && activeConfirmation != null) {
                    _assistantState.value = FridayState.AWAITING_CONFIRMATION
                    delay(200L)
                    startCommandCapture(isFollowUp = false)
                } else {
                    val settings = preferencesRepository.getCurrentSettings()
                    val shouldFollowUp = settings.followUpModeEnabled &&
                        !inFollowUpTurn &&
                        !text.contains("cancelled", ignoreCase = true) &&
                        !text.contains("locking screen", ignoreCase = true)
                    if (shouldFollowUp) {
                        delay(260L)
                        startCommandCapture(isFollowUp = true)
                    } else {
                        returnToStandbyOrIdle()
                    }
                }
            }
        }
    }

    private fun clearPendingConfirmation() {
        activeConfirmation = null
        _pendingConfirmationUi.value = null
    }

    private fun returnToStandbyOrIdle() {
        if (_serviceRunning.value) {
            resumeWakeWordListening()
        } else {
            _assistantState.value = FridayState.IDLE
        }
    }
}
