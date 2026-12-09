package com.example

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.core.ai.configureAppCheck
import com.example.ui.FridayMainViewModel
import com.example.ui.screens.DebugScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LiveConversationScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.PrivacyDashboardScreen
import com.example.ui.screens.RoutinesScreen
import com.example.ui.screens.SelfCheckScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.ThingsToSayScreen
import com.example.ui.screens.VisionCameraScreen
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.DeepCyanContainer
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.FridayTheme
import com.example.ui.theme.MidnightDeck
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SilverMist
import dagger.hilt.android.AndroidEntryPoint

object FridayRoutes {
    const val HOME = "home"
    const val HISTORY = "history"
    const val SELF_CHECK = "self_check"
    const val SETTINGS = "settings"
    const val THINGS_TO_SAY = "things_to_say"
    const val LIVE_CONVERSATION = "live_conversation"
    const val ROUTINES = "routines"
    const val PRIVACY_DASHBOARD = "privacy_dashboard"
    const val DEBUG_CONSOLE = "debug_console"
    const val VISION_CAMERA_PATTERN = "vision_camera?mode={mode}&front={front}&countdown={countdown}&lang={lang}"
}

private data class BottomNavTab(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val autoListenTrigger = mutableLongStateOf(0L)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // MUST run before Compose UI, ViewModels, or any Firebase AI Logic call
        configureAppCheck(this, intent)
        handleWakeIntent(intent)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContent {
            FridayTheme {
                FridayAppRoot(autoListenNonce = autoListenTrigger.longValue)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleWakeIntent(intent)
    }

    private fun handleWakeIntent(intent: Intent?) {
        if (intent == null) return
        val shouldListen = intent.getBooleanExtra(EXTRA_AUTO_LISTEN, false) ||
            intent.action == Intent.ACTION_ASSIST ||
            intent.action == Intent.ACTION_VOICE_COMMAND ||
            intent.action == ACTION_WAKE_FRIDAY
        if (shouldListen) {
            autoListenTrigger.longValue = System.currentTimeMillis()
            intent.removeExtra(EXTRA_AUTO_LISTEN)
        }
    }

    companion object {
        const val ACTION_WAKE_FRIDAY = "com.example.friday.ACTION_WAKE"
        const val EXTRA_AUTO_LISTEN = "extra_auto_listen"
    }
}

@Composable
private fun FridayAppRoot(
    autoListenNonce: Long,
    viewModel: FridayMainViewModel = hiltViewModel()
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val assistantState by viewModel.assistantState.collectAsStateWithLifecycle()
    val liveTranscript by viewModel.liveTranscript.collectAsStateWithLifecycle()
    val orbAmplitude by viewModel.orbAmplitude.collectAsStateWithLifecycle()
    val serviceRunning by viewModel.serviceRunning.collectAsStateWithLifecycle()
    val pendingConfirmation by viewModel.pendingConfirmation.collectAsStateWithLifecycle()
    val wakeEngineStatus by viewModel.wakeEngineStatus.collectAsStateWithLifecycle()
    val availableVoices by viewModel.availableVoices.collectAsStateWithLifecycle()
    val recentMessages by viewModel.recentMessages.collectAsStateWithLifecycle()
    val allMessages by viewModel.allMessages.collectAsStateWithLifecycle()
    val memories by viewModel.memories.collectAsStateWithLifecycle()
    val reminders by viewModel.reminders.collectAsStateWithLifecycle()
    val routines by viewModel.routines.collectAsStateWithLifecycle()
    val shortcuts by viewModel.shortcuts.collectAsStateWithLifecycle()
    val nicknames by viewModel.nicknames.collectAsStateWithLifecycle()
    val selfCheckItems by viewModel.selfCheckItems.collectAsStateWithLifecycle()
    val voskImportMessage by viewModel.voskImportMessage.collectAsStateWithLifecycle()
    val isTorchOn by viewModel.isTorchOn.collectAsStateWithLifecycle()
    val isPhoneRinging by viewModel.isPhoneRinging.collectAsStateWithLifecycle()
    val isLiveMode by viewModel.isLiveMode.collectAsStateWithLifecycle()
    val liveStreamingText by viewModel.liveStreamingText.collectAsStateWithLifecycle()
    val liveTurnCount by viewModel.liveTurnCount.collectAsStateWithLifecycle()
    val telemetryEvents by viewModel.telemetryEvents.collectAsStateWithLifecycle()
    val isVoiceMatchRecording by viewModel.isVoiceMatchRecording.collectAsStateWithLifecycle()
    val voiceMatchStep by viewModel.voiceMatchStep.collectAsStateWithLifecycle()
    val voiceMatchScore by viewModel.voiceMatchScore.collectAsStateWithLifecycle()
    val voiceMatchStatus by viewModel.voiceMatchStatus.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()

    // Re-check permissions & services whenever user returns from Android Settings
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshDiagnostics()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (!settings.onboardingCompleted) {
        OnboardingScreen(
            initialName = settings.userName,
            hasPermission = { viewModel.hasPermission(it) },
            onComplete = { name -> viewModel.completeOnboarding(name) }
        )
        return
    }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    // Auto-start listening when launched from Default Assistant gesture, Widget, or Quick Settings tile
    LaunchedEffect(autoListenNonce) {
        if (autoListenNonce > 0L && viewModel.hasPermission(Manifest.permission.RECORD_AUDIO)) {
            viewModel.startManualListening()
        }
    }

    // Handle voice-triggered navigation (e.g., "Things you can say", "Scan QR", "Take a selfie")
    LaunchedEffect(Unit) {
        viewModel.navigationEvents.collect { targetRoute ->
            navController.navigate(targetRoute) {
                launchSingleTop = true
            }
        }
    }

    val navTabs = listOf(
        BottomNavTab(FridayRoutes.HOME, R.string.nav_home, Icons.Filled.GraphicEq, Icons.Outlined.GraphicEq),
        BottomNavTab(FridayRoutes.HISTORY, R.string.nav_history, Icons.Filled.History, Icons.Outlined.History),
        BottomNavTab(FridayRoutes.SELF_CHECK, R.string.nav_self_check, Icons.Filled.HealthAndSafety, Icons.Outlined.HealthAndSafety),
        BottomNavTab(FridayRoutes.SETTINGS, R.string.nav_settings, Icons.Filled.Settings, Icons.Outlined.Settings)
    )

    val issuesCount = selfCheckItems.count { !it.isHealthy && !it.isOptional }
    val showBottomBar = currentRoute != FridayRoutes.THINGS_TO_SAY &&
        currentRoute != FridayRoutes.LIVE_CONVERSATION &&
        currentRoute != FridayRoutes.ROUTINES &&
        currentRoute != FridayRoutes.PRIVACY_DASHBOARD &&
        currentRoute != FridayRoutes.DEBUG_CONSOLE &&
        currentRoute?.startsWith("vision_camera") != true

    Scaffold(
        containerColor = ObsidianVoid,
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(
                    containerColor = MidnightDeck,
                    windowInsets = WindowInsets.navigationBars
                ) {
                    navTabs.forEach { tab ->
                        val selected = backStackEntry?.destination?.hierarchy?.any { it.route == tab.route } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                val iconVector = if (selected) tab.selectedIcon else tab.unselectedIcon
                                if (tab.route == FridayRoutes.SELF_CHECK && issuesCount > 0) {
                                    BadgedBox(
                                        badge = {
                                            Badge(containerColor = CoralAlert) {
                                                Text(issuesCount.toString())
                                            }
                                        }
                                    ) {
                                        Icon(iconVector, contentDescription = stringResource(tab.labelRes))
                                    }
                                } else {
                                    Icon(iconVector, contentDescription = stringResource(tab.labelRes))
                                }
                            },
                            label = {
                                Text(
                                    text = stringResource(tab.labelRes),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = ElectricCyan,
                                selectedTextColor = ElectricCyan,
                                indicatorColor = DeepCyanContainer,
                                unselectedIconColor = SilverMist,
                                unselectedTextColor = SilverMist
                            ),
                            modifier = Modifier.testTag("nav_${tab.route}")
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
        ) {
            NavHost(
                navController = navController,
                startDestination = FridayRoutes.HOME
            ) {
                composable(FridayRoutes.HOME) {
                    HomeScreen(
                        settings = settings,
                        assistantState = assistantState,
                        orbAmplitude = orbAmplitude,
                        liveTranscript = liveTranscript,
                        serviceRunning = serviceRunning,
                        wakeEngineStatus = wakeEngineStatus,
                        pendingConfirmation = pendingConfirmation,
                        recentMessages = recentMessages,
                        isTorchOn = isTorchOn,
                        isPhoneRinging = isPhoneRinging,
                        isOnline = isOnline,
                        hasMicPermission = viewModel.hasPermission(Manifest.permission.RECORD_AUDIO),
                        onOrbTapped = { viewModel.onOrbTapped() },
                        onToggleService = { viewModel.toggleListenerService() },
                        onMicPermissionGranted = {
                            viewModel.refreshDiagnostics()
                            viewModel.startListenerServiceIfPermitted()
                        },
                        onSubmitCommand = { viewModel.submitTypedCommand(it) },
                        onConfirmPending = { viewModel.confirmPending() },
                        onCancelPending = { viewModel.cancelPending() },
                        onClearTimer = { viewModel.clearActiveTimer() },
                        onStopPhoneRinging = { viewModel.stopFindMyPhoneBeacon() },
                        onOpenLiveMode = {
                            navController.navigate(FridayRoutes.LIVE_CONVERSATION) { launchSingleTop = true }
                        },
                        onOpenRoutines = {
                            navController.navigate(FridayRoutes.ROUTINES) { launchSingleTop = true }
                        },
                        onOpenVision = {
                            navController.navigate("vision_camera?mode=ocr&front=false&countdown=0&lang=english") {
                                launchSingleTop = true
                            }
                        },
                        onOpenThingsToSay = {
                            navController.navigate(FridayRoutes.THINGS_TO_SAY) { launchSingleTop = true }
                        }
                    )
                }

                composable(FridayRoutes.HISTORY) {
                    HistoryScreen(
                        messages = allMessages,
                        memories = memories,
                        reminders = reminders,
                        nicknames = nicknames,
                        onDeleteMessage = { viewModel.deleteMessage(it) },
                        onClearHistory = { viewModel.clearHistory() },
                        onAddMemory = { fact, cat -> viewModel.addMemory(fact, cat) },
                        onDeleteMemory = { viewModel.deleteMemory(it) },
                        onClearMemories = { viewModel.clearAllMemories() },
                        onToggleReminder = { id, done -> viewModel.toggleReminderCompleted(id, done) },
                        onDeleteReminder = { viewModel.deleteReminder(it) },
                        onSaveNickname = { nick, name, num -> viewModel.saveNickname(nick, name, num) },
                        onDeleteNickname = { viewModel.deleteNickname(it) }
                    )
                }

                composable(FridayRoutes.SELF_CHECK) {
                    SelfCheckScreen(
                        items = selfCheckItems,
                        batteryGuides = viewModel.batteryGuides,
                        voskImportMessage = voskImportMessage,
                        onRefresh = { viewModel.refreshDiagnostics() },
                        onStartService = { viewModel.startListenerServiceIfPermitted() },
                        onImportVoskZip = { viewModel.importVoskModelZip(it) },
                        onDismissVoskMessage = { viewModel.dismissVoskImportMessage() }
                    )
                }

                composable(FridayRoutes.SETTINGS) {
                    SettingsScreen(
                        settings = settings,
                        wakeEngineStatus = wakeEngineStatus,
                        availableVoices = availableVoices,
                        voskImportMessage = voskImportMessage,
                        isVoiceMatchRecording = isVoiceMatchRecording,
                        voiceMatchStep = voiceMatchStep,
                        voiceMatchScore = voiceMatchScore,
                        voiceMatchStatus = voiceMatchStatus,
                        onUpdateUserName = { viewModel.updateUserName(it) },
                        onUpdateWakePhrases = { viewModel.updateWakePhrases(it) },
                        onUpdateWakeEnabled = { viewModel.updateWakeWordEnabled(it) },
                        onUpdateWakeSensitivity = { viewModel.updateWakeSensitivity(it) },
                        onUpdateWakeEngineMode = { viewModel.updateWakeEngineMode(it) },
                        onUpdateLanguage = { viewModel.updateAssistantLanguage(it) },
                        onImportVoskZip = { viewModel.importVoskModelZip(it) },
                        onUpdateTtsVoice = { viewModel.updateTtsVoice(it) },
                        onUpdateTtsRate = { viewModel.updateTtsRate(it) },
                        onUpdateTtsPitch = { viewModel.updateTtsPitch(it) },
                        onUpdateWhisperMode = { viewModel.updateWhisperMode(it) },
                        onUpdateVoiceMatchEnabled = { viewModel.updateVoiceMatchEnabled(it) },
                        onRecordVoiceMatchSample = { viewModel.recordVoiceMatchSample() },
                        onVerifyVoiceMatch = { viewModel.verifyVoiceMatchNow() },
                        onClearVoiceProfile = { viewModel.clearVoiceProfile() },
                        onTestVoice = { viewModel.testVoice() },
                        onUpdateConfirmBeforeCall = { viewModel.updateConfirmBeforeCall(it) },
                        onUpdateLockScreenRestrict = { viewModel.updateLockScreenRestrictSensitive(it) },
                        onUpdateFloatingBubble = { viewModel.updateFloatingBubbleEnabled(it) },
                        onUpdateFollowUpMode = { viewModel.updateFollowUpMode(it) },
                        onUpdateProactiveEnabled = { viewModel.updateProactiveEnabled(it) },
                        onUpdateAppAgentEnabled = { viewModel.updateAppAgentEnabled(it) },
                        onUpdateLowBatteryThreshold = { viewModel.updateLowBatteryThreshold(it) },
                        onOpenRoutines = {
                            navController.navigate(FridayRoutes.ROUTINES) { launchSingleTop = true }
                        },
                        onOpenPrivacyDashboard = {
                            navController.navigate(FridayRoutes.PRIVACY_DASHBOARD) { launchSingleTop = true }
                        },
                        onOpenDebugConsole = {
                            navController.navigate(FridayRoutes.DEBUG_CONSOLE) { launchSingleTop = true }
                        },
                        onOpenThingsToSay = {
                            navController.navigate(FridayRoutes.THINGS_TO_SAY) { launchSingleTop = true }
                        },
                        onReplayOnboarding = { viewModel.replayOnboarding() }
                    )
                }

                composable(FridayRoutes.PRIVACY_DASHBOARD) {
                    PrivacyDashboardScreen(
                        settings = settings,
                        messageCount = allMessages.size,
                        memoryCount = memories.size,
                        routineCount = routines.size,
                        shortcutCount = shortcuts.size,
                        onBack = { navController.popBackStack() },
                        onToggleLocalOnlyMode = { viewModel.updateLocalOnlyPrivacyMode(it) },
                        onToggleLockScreenSafety = { viewModel.updateLockScreenRestrictSensitive(it) },
                        onClearHistory = { viewModel.clearHistory() },
                        onClearMemories = { viewModel.clearAllMemories() },
                        onClearVoiceProfile = { viewModel.clearVoiceProfile() }
                    )
                }

                composable(FridayRoutes.DEBUG_CONSOLE) {
                    DebugScreen(
                        settings = settings,
                        assistantState = assistantState,
                        wakeEngineStatus = wakeEngineStatus,
                        orbAmplitude = orbAmplitude,
                        isOnline = isOnline,
                        registeredCommandCount = viewModel.registeredCommandCount,
                        lastVoiceMatchScore = voiceMatchScore,
                        telemetryEvents = telemetryEvents,
                        onBack = { navController.popBackStack() },
                        onSimulateParse = { query -> viewModel.simulateOfflineParse(query) },
                        onClearTelemetry = { viewModel.clearTelemetry() }
                    )
                }

                composable(FridayRoutes.LIVE_CONVERSATION) {
                    LiveConversationScreen(
                        assistantState = assistantState,
                        orbAmplitude = orbAmplitude,
                        liveTranscript = liveTranscript,
                        liveStreamingText = liveStreamingText,
                        liveTurnCount = liveTurnCount,
                        isLiveMode = isLiveMode,
                        hasMicPermission = viewModel.hasPermission(Manifest.permission.RECORD_AUDIO),
                        onStartLive = { viewModel.startLiveMode() },
                        onInterruptOrSpeak = { viewModel.interruptLiveAndListen() },
                        onStopLiveSilently = {
                            if (viewModel.isLiveMode.value) {
                                viewModel.stopLiveMode()
                            }
                        },
                        onEndLiveAndExit = {
                            viewModel.stopLiveMode()
                            navController.popBackStack()
                        }
                    )
                }

                composable(FridayRoutes.ROUTINES) {
                    RoutinesScreen(
                        routines = routines,
                        shortcuts = shortcuts,
                        onBack = { navController.popBackStack() },
                        onRunRoutine = { routine -> viewModel.runRoutineNow(routine) },
                        onToggleRoutineEnabled = { id, enabled -> viewModel.setRoutineEnabled(id, enabled) },
                        onSaveRoutine = { name, phrase, type, steps ->
                            viewModel.saveRoutine(name, phrase, type, steps)
                        },
                        onDeleteRoutine = { id -> viewModel.deleteRoutine(id) },
                        onRunShortcutCommand = { cmd ->
                            navController.popBackStack()
                            viewModel.submitTypedCommand(cmd)
                        },
                        onSaveShortcut = { spoken, mapped -> viewModel.saveShortcut(spoken, mapped) },
                        onDeleteShortcut = { id -> viewModel.deleteShortcut(id) }
                    )
                }

                composable(FridayRoutes.THINGS_TO_SAY) {
                    ThingsToSayScreen(
                        commandsByCategory = viewModel.commandsByCategory,
                        onBack = { navController.popBackStack() },
                        onTryCommand = { phrase ->
                            navController.popBackStack()
                            viewModel.submitTypedCommand(phrase)
                        }
                    )
                }

                composable(
                    route = FridayRoutes.VISION_CAMERA_PATTERN,
                    arguments = listOf(
                        navArgument("mode") { type = NavType.StringType; defaultValue = "ocr" },
                        navArgument("front") { type = NavType.BoolType; defaultValue = false },
                        navArgument("countdown") { type = NavType.IntType; defaultValue = 0 },
                        navArgument("lang") { type = NavType.StringType; defaultValue = "english" }
                    )
                ) { entry ->
                    VisionCameraScreen(
                        initialMode = entry.arguments?.getString("mode") ?: "ocr",
                        initialUseFrontCamera = entry.arguments?.getBoolean("front") ?: false,
                        initialCountdownSeconds = entry.arguments?.getInt("countdown") ?: 0,
                        targetLanguage = entry.arguments?.getString("lang") ?: "english",
                        visionProcessor = viewModel.visionProcessor,
                        onSpeakResult = { spoken -> viewModel.speakText(spoken) },
                        onBack = { navController.popBackStack() }
                    )
                }
            }
        }
    }
}
