package com.example.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.ai.FridayGeminiBrain
import com.example.core.diagnostics.FridayTelemetryStore
import com.example.core.diagnostics.OemBatteryGuide
import com.example.core.diagnostics.SelfCheckDiagnostics
import com.example.core.diagnostics.SelfCheckItem
import com.example.core.diagnostics.TelemetryEvent
import com.example.core.vision.OnDeviceVisionProcessor
import com.example.core.voice.FridayRuntimeController
import com.example.core.voice.FridayState
import com.example.core.voice.PendingConfirmationUi
import com.example.core.voice.TtsVoiceOption
import com.example.core.voice.VoiceMatchManager
import com.example.core.voice.VoskWakeWordEngine
import com.example.core.voice.WakeEngineStatus
import com.example.core.voice.WakeWordCoordinator
import com.example.data.local.AssistantLanguage
import com.example.data.local.ChatMessageEntity
import com.example.data.local.ContactNicknameEntity
import com.example.data.local.FridayPreferencesRepository
import com.example.data.local.FridaySettings
import com.example.data.local.MessageRole
import com.example.data.local.PersonalMemory
import com.example.data.local.ReminderEntity
import com.example.data.local.RoutineEntity
import com.example.data.local.RoutineTriggerType
import com.example.data.local.VoiceShortcutEntity
import com.example.data.local.WakeEngineMode
import com.example.data.repository.FridayHistoryRepository
import com.example.data.repository.FridayMemoryRepository
import com.example.data.repository.FridayReminderRepository
import com.example.data.repository.FridayRoutineRepository
import com.example.domain.command.CommandCategory
import com.example.domain.command.CommandRegistry
import com.example.domain.command.CommandResult
import com.example.domain.command.FridayCommand
import com.example.domain.command.FuzzyMatcher
import com.example.domain.command.OfflineCommandParser
import com.example.domain.command.ParsedIntent
import com.example.domain.command.impl.FindMyPhoneCommand
import com.example.domain.command.impl.FlashlightCommand
import com.example.domain.command.impl.RoutineCommand
import com.example.service.FridayListenerService
import com.example.service.FridayOverlayService
import com.example.service.ProactiveBriefingWorker
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class FridayMainViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val preferencesRepository: FridayPreferencesRepository,
    private val historyRepository: FridayHistoryRepository,
    private val memoryRepository: FridayMemoryRepository,
    private val reminderRepository: FridayReminderRepository,
    private val routineRepository: FridayRoutineRepository,
    private val geminiBrain: FridayGeminiBrain,
    val visionProcessor: OnDeviceVisionProcessor,
    private val runtimeController: FridayRuntimeController,
    private val voskWakeWordEngine: VoskWakeWordEngine,
    private val wakeWordCoordinator: WakeWordCoordinator,
    private val diagnostics: SelfCheckDiagnostics,
    private val commandRegistry: CommandRegistry,
    private val offlineCommandParser: OfflineCommandParser,
    private val flashlightCommand: FlashlightCommand,
    private val routineCommand: RoutineCommand,
    private val findMyPhoneCommand: FindMyPhoneCommand,
    private val voiceMatchManager: VoiceMatchManager,
    private val telemetryStore: FridayTelemetryStore
) : ViewModel() {

    val settings: StateFlow<FridaySettings> = preferencesRepository.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = FridaySettings()
    )

    val assistantState: StateFlow<FridayState> = runtimeController.assistantState
    val liveTranscript: StateFlow<String> = runtimeController.liveTranscript
    val lastFridayReply: StateFlow<String> = runtimeController.lastFridayReply
    val orbAmplitude: StateFlow<Float> = runtimeController.orbAmplitude
    val serviceRunning: StateFlow<Boolean> = runtimeController.serviceRunning
    val pendingConfirmation: StateFlow<PendingConfirmationUi?> = runtimeController.pendingConfirmationUi
    val wakeEngineStatus: StateFlow<WakeEngineStatus> = runtimeController.wakeEngineStatus
    val availableVoices: StateFlow<List<TtsVoiceOption>> = runtimeController.availableVoices
    val navigationEvents: SharedFlow<String> = runtimeController.navigationEvents
    val isTorchOn: StateFlow<Boolean> = flashlightCommand.isTorchOn
    val isLiveMode: StateFlow<Boolean> = runtimeController.isLiveMode
    val liveStreamingText: StateFlow<String> = runtimeController.liveStreamingText
    val liveTurnCount: StateFlow<Int> = runtimeController.liveTurnCount
    val isPhoneRinging: StateFlow<Boolean> = findMyPhoneCommand.isRinging
    val telemetryEvents: StateFlow<List<TelemetryEvent>> = telemetryStore.events
    val isVoiceMatchRecording: StateFlow<Boolean> = voiceMatchManager.isRecordingSample
    val voiceMatchStep: StateFlow<Int> = voiceMatchManager.enrollmentStep
    val voiceMatchScore: StateFlow<Float?> = voiceMatchManager.lastVerificationScore
    val voiceMatchStatus: StateFlow<String> = voiceMatchManager.statusMessage
    val registeredCommandCount: Int = commandRegistry.allCommands.size

    val recentMessages: StateFlow<List<ChatMessageEntity>> = historyRepository.recentMessages.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    val allMessages: StateFlow<List<ChatMessageEntity>> = historyRepository.allMessages.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    val nicknames: StateFlow<List<ContactNicknameEntity>> = historyRepository.allNicknames.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    val memories: StateFlow<List<PersonalMemory>> = memoryRepository.allMemories.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    val reminders: StateFlow<List<ReminderEntity>> = reminderRepository.allReminders.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    val routines: StateFlow<List<RoutineEntity>> = routineRepository.allRoutines.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    val shortcuts: StateFlow<List<VoiceShortcutEntity>> = routineRepository.allShortcuts.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    private val _isOnline = MutableStateFlow(geminiBrain.isOnline())
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private val _selfCheckItems = MutableStateFlow<List<SelfCheckItem>>(emptyList())
    val selfCheckItems: StateFlow<List<SelfCheckItem>> = _selfCheckItems.asStateFlow()

    private val _voskImportMessage = MutableStateFlow<String?>(null)
    val voskImportMessage: StateFlow<String?> = _voskImportMessage.asStateFlow()

    val batteryGuides: List<OemBatteryGuide> = diagnostics.getBatteryGuides()
    val commandsByCategory: Map<CommandCategory, List<FridayCommand>> = commandRegistry.getByCategory()

    init {
        refreshDiagnostics()
        viewModelScope.launch {
            routineRepository.ensureStarterRoutines()
        }
        viewModelScope.launch {
            serviceRunning.collect {
                refreshDiagnostics()
            }
        }
    }

    fun refreshDiagnostics() {
        _isOnline.value = geminiBrain.isOnline()
        _selfCheckItems.value = diagnostics.runChecks(serviceRunning.value)
    }

    fun hasPermission(permission: String): Boolean = diagnostics.hasPermission(permission)

    fun onOrbTapped() = runtimeController.onOrbTapped()

    fun startManualListening() = runtimeController.startManualListening()

    fun speakText(text: String) = runtimeController.testVoice(text)

    fun submitTypedCommand(text: String) {
        _isOnline.value = geminiBrain.isOnline()
        runtimeController.submitTypedCommand(text)
    }

    fun confirmPending() = runtimeController.confirmPendingFromUi()

    fun cancelPending() = runtimeController.cancelPendingFromUi()

    fun toggleListenerService(): Boolean {
        return if (serviceRunning.value) {
            FridayListenerService.stop(appContext)
            false
        } else {
            val started = FridayListenerService.start(appContext)
            refreshDiagnostics()
            started
        }
    }

    fun startListenerServiceIfPermitted(): Boolean {
        val started = FridayListenerService.start(appContext)
        refreshDiagnostics()
        return started
    }

    fun completeOnboarding(userName: String) {
        viewModelScope.launch {
            preferencesRepository.setUserName(userName)
            preferencesRepository.setOnboardingCompleted(true)
            FridayListenerService.start(appContext)
            refreshDiagnostics()
        }
    }

    fun replayOnboarding() {
        viewModelScope.launch {
            preferencesRepository.setOnboardingCompleted(false)
        }
    }

    fun updateUserName(name: String) {
        viewModelScope.launch { preferencesRepository.setUserName(name) }
    }

    fun updateWakePhrases(raw: String) {
        viewModelScope.launch {
            preferencesRepository.setWakePhrases(raw)
            if (serviceRunning.value) {
                runtimeController.resumeWakeWordListening()
            }
        }
    }

    fun updateWakeWordEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setWakeWordEnabled(enabled)
            if (enabled) {
                FridayListenerService.start(appContext)
            } else {
                FridayListenerService.stop(appContext)
            }
        }
    }

    fun updateWakeSensitivity(value: Float) {
        viewModelScope.launch {
            preferencesRepository.setWakeSensitivity(value)
            if (serviceRunning.value) {
                runtimeController.resumeWakeWordListening()
            }
        }
    }

    fun updateWakeEngineMode(mode: WakeEngineMode) {
        viewModelScope.launch {
            preferencesRepository.setWakeEngineMode(mode)
            wakeWordCoordinator.refreshModelStatus(mode)
            if (serviceRunning.value) {
                runtimeController.resumeWakeWordListening()
            }
            refreshDiagnostics()
        }
    }

    fun updateTtsVoice(voiceName: String) {
        viewModelScope.launch { preferencesRepository.setTtsVoiceName(voiceName) }
    }

    fun updateTtsRate(rate: Float) {
        viewModelScope.launch { preferencesRepository.setTtsSpeechRate(rate) }
    }

    fun updateTtsPitch(pitch: Float) {
        viewModelScope.launch { preferencesRepository.setTtsPitch(pitch) }
    }

    fun testVoice() {
        val name = settings.value.userName
        runtimeController.testVoice(
            "Hello $name. Friday is online with Gemini ready whenever you say ${settings.value.primaryWakePhrase}."
        )
    }

    fun updateConfirmBeforeCall(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setConfirmBeforeCall(enabled) }
    }

    fun updateLockScreenRestrictSensitive(restrict: Boolean) {
        viewModelScope.launch { preferencesRepository.setLockScreenRestrictSensitive(restrict) }
    }

    fun updateFloatingBubbleEnabled(enabled: Boolean) {
        viewModelScope.launch {
            if (enabled) {
                if (Settings.canDrawOverlays(appContext)) {
                    preferencesRepository.setFloatingBubbleEnabled(true)
                    FridayOverlayService.start(appContext)
                } else {
                    preferencesRepository.setFloatingBubbleEnabled(false)
                    runCatching {
                        appContext.startActivity(
                            Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:${appContext.packageName}")
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
            } else {
                preferencesRepository.setFloatingBubbleEnabled(false)
                FridayOverlayService.stop(appContext)
            }
            refreshDiagnostics()
        }
    }

    fun updateLowBatteryThreshold(pct: Int) {
        viewModelScope.launch { preferencesRepository.setPauseBelowBatteryPct(pct) }
    }

    fun clearActiveTimer() {
        viewModelScope.launch { preferencesRepository.clearActiveTimer() }
    }

    fun saveNickname(nickname: String, contactName: String, phoneNumber: String) {
        if (nickname.isBlank() || contactName.isBlank()) return
        viewModelScope.launch {
            historyRepository.saveNickname(nickname, contactName, phoneNumber)
        }
    }

    fun deleteNickname(id: Long) {
        viewModelScope.launch { historyRepository.deleteNickname(id) }
    }

    fun deleteMessage(id: Long) {
        viewModelScope.launch { historyRepository.deleteMessage(id) }
    }

    fun clearHistory() {
        viewModelScope.launch {
            historyRepository.clearHistory()
            geminiBrain.clearSession()
        }
    }

    fun addMemory(fact: String, category: String = "Personal") {
        if (fact.isBlank()) return
        viewModelScope.launch {
            memoryRepository.remember(fact, category)
        }
    }

    fun deleteMemory(id: Long) {
        viewModelScope.launch { memoryRepository.deleteMemory(id) }
    }

    fun clearAllMemories() {
        viewModelScope.launch { memoryRepository.clearAllMemories() }
    }

    fun toggleReminderCompleted(id: Long, completed: Boolean) {
        viewModelScope.launch { reminderRepository.markCompleted(id, completed) }
    }

    fun deleteReminder(id: Long) {
        viewModelScope.launch { reminderRepository.deleteReminder(id) }
    }

    fun importVoskModelZip(uri: Uri) {
        viewModelScope.launch {
            _voskImportMessage.value = "Extracting Vosk offline model…"
            val result = withContext(Dispatchers.IO) {
                voskWakeWordEngine.importModelZip(uri)
            }
            result.onSuccess {
                wakeWordCoordinator.refreshModelStatus(settings.value.wakeEngineMode)
                refreshDiagnostics()
                _voskImportMessage.value = "Vosk offline model installed! Switching to offline keyword spotting."
                if (serviceRunning.value) {
                    runtimeController.resumeWakeWordListening()
                }
            }.onFailure { err ->
                _voskImportMessage.value = "Import failed: ${err.localizedMessage ?: "invalid ZIP"}"
            }
        }
    }

    fun dismissVoskImportMessage() {
        _voskImportMessage.value = null
    }

    // Phase 4: Live Conversation, Routines, Shortcuts, Find My Phone & Proactive controls
    fun startLiveMode() = runtimeController.startLiveMode()

    fun interruptLiveAndListen() = runtimeController.interruptLiveAndListen()

    fun stopLiveMode() = runtimeController.stopLiveMode()

    fun stopFindMyPhoneBeacon() = findMyPhoneCommand.stopBeacon()

    fun runRoutineNow(routine: RoutineEntity) {
        viewModelScope.launch {
            val userName = settings.value.userName
            val result = withContext(Dispatchers.IO) {
                routineCommand.executeRoutineEntity(routine, userName)
            }
            val spoken = when (result) {
                is CommandResult.Success -> result.spokenResponse
                is CommandResult.Error -> result.spokenResponse
                else -> "${routine.name} finished."
            }
            val display = when (result) {
                is CommandResult.Success -> result.displayResponse
                is CommandResult.Error -> result.spokenResponse
                else -> spoken
            }
            historyRepository.recordMessage(
                role = MessageRole.FRIDAY,
                text = display,
                commandId = "run_routine",
                source = "ROUTINE",
                isError = result is CommandResult.Error
            )
            runtimeController.testVoice(spoken)
        }
    }

    fun saveRoutine(
        name: String,
        triggerPhrase: String,
        triggerType: RoutineTriggerType,
        stepsRaw: String
    ) {
        if (name.isBlank() || stepsRaw.isBlank()) return
        viewModelScope.launch {
            routineRepository.saveRoutine(name, triggerPhrase, triggerType, stepsRaw)
        }
    }

    fun setRoutineEnabled(id: Long, enabled: Boolean) {
        viewModelScope.launch { routineRepository.setRoutineEnabled(id, enabled) }
    }

    fun deleteRoutine(id: Long) {
        viewModelScope.launch { routineRepository.deleteRoutine(id) }
    }

    fun saveShortcut(spokenPhrase: String, mappedCommand: String) {
        if (spokenPhrase.isBlank() || mappedCommand.isBlank()) return
        viewModelScope.launch {
            routineRepository.saveShortcut(spokenPhrase, mappedCommand)
        }
    }

    fun deleteShortcut(id: Long) {
        viewModelScope.launch { routineRepository.deleteShortcut(id) }
    }

    fun updateFollowUpMode(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setFollowUpModeEnabled(enabled) }
    }

    fun updateProactiveEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setProactiveEnabled(enabled)
            if (enabled) {
                ProactiveBriefingWorker.schedule(appContext)
            } else {
                ProactiveBriefingWorker.cancel(appContext)
            }
        }
    }

    // Phase 5: Multilingual, Whisper Mode, Voice Match, App Agent, Privacy & Debug Sandbox
    fun updateAssistantLanguage(language: AssistantLanguage) {
        viewModelScope.launch { preferencesRepository.setAssistantLanguage(language) }
    }

    fun updateWhisperMode(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setWhisperModeEnabled(enabled) }
    }

    fun updateVoiceMatchEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setVoiceMatchEnabled(enabled) }
    }

    fun updateAppAgentEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setAppAgentEnabled(enabled) }
    }

    fun updateLocalOnlyPrivacyMode(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setLocalOnlyPrivacyMode(enabled) }
    }

    fun recordVoiceMatchSample() {
        viewModelScope.launch {
            voiceMatchManager.recordEnrollmentSample()
        }
    }

    fun verifyVoiceMatchNow() {
        viewModelScope.launch {
            voiceMatchManager.verifyLiveVoice()
        }
    }

    fun clearVoiceProfile() {
        viewModelScope.launch {
            voiceMatchManager.clearVoiceProfile()
        }
    }

    fun clearTelemetry() {
        telemetryStore.clear()
    }

    fun simulateOfflineParse(input: String): String {
        val wakePhrases = settings.value.wakePhrases
        val stripped = offlineCommandParser.stripWakePrefix(input, wakePhrases)
        val normalized = FuzzyMatcher.normalizeWithSynonyms(stripped)
        return when (val parsed = offlineCommandParser.parse(input, wakePhrases)) {
            is ParsedIntent.MatchedCommand -> {
                val m = parsed.match
                "ROUTE: OFFLINE (${(m.confidence * 100).toInt()}%)\n" +
                    "Command: ${m.command.id} (${m.command.displayName})\n" +
                    "Summary: ${m.summary}\n" +
                    "Params: ${m.params}\n" +
                    "Normalized: \"$normalized\""
            }
            is ParsedIntent.StopSpeaking -> "ROUTE: INTERRUPT_SPEECH\nNormalized: \"$normalized\""
            is ParsedIntent.ConfirmYes -> "ROUTE: CONFIRM_YES"
            is ParsedIntent.ConfirmNo -> "ROUTE: CONFIRM_NO"
            is ParsedIntent.Unmatched -> {
                val cloudNote = if (settings.value.localOnlyPrivacyMode) {
                    "BLOCKED (Local-Only Privacy Mode is ON)"
                } else {
                    "GEMINI CLOUD BRAIN (Function Calling)"
                }
                "ROUTE: $cloudNote\nStripped: \"$stripped\"\nNormalized: \"$normalized\""
            }
        }
    }
}
