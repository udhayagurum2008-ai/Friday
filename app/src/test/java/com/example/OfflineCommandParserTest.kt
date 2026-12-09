package com.example

import android.content.Context
import android.content.ContextWrapper
import com.example.core.ai.FridayGeminiBrain
import com.example.core.device.LocationHelper
import com.example.core.diagnostics.FridayTelemetryStore
import com.example.core.security.MemoryCrypto
import com.example.core.vision.OnDeviceVisionProcessor
import com.example.core.voice.VoiceMatchManager
import com.example.data.local.FridayDao
import com.example.data.local.FridayPreferencesRepository
import com.example.data.repository.FridayHistoryRepository
import com.example.data.repository.FridayMemoryRepository
import com.example.data.repository.FridayReminderRepository
import com.example.data.repository.FridayRoutineRepository
import com.example.domain.command.CommandRegistry
import com.example.domain.command.FuzzyMatcher
import com.example.domain.command.OfflineCommandParser
import com.example.domain.command.ParsedIntent
import com.example.domain.command.impl.AlarmTimerCommand
import com.example.domain.command.impl.AppAgentCommand
import com.example.domain.command.impl.CalendarCommand
import com.example.domain.command.impl.CallContactCommand
import com.example.domain.command.impl.CameraVisionCommand
import com.example.domain.command.impl.ClipboardCommand
import com.example.domain.command.impl.DeviceStatusCommand
import com.example.domain.command.impl.FindMyPhoneCommand
import com.example.domain.command.impl.FlashlightCommand
import com.example.domain.command.impl.HelpCommand
import com.example.domain.command.impl.MediaControlCommand
import com.example.domain.command.impl.NavigationCommand
import com.example.domain.command.impl.NotificationsCommand
import com.example.domain.command.impl.OpenAppCommand
import com.example.domain.command.impl.PersonalMemoryCommand
import com.example.domain.command.impl.ReminderCommand
import com.example.domain.command.impl.RoutineCommand
import com.example.domain.command.impl.ScreenControlCommand
import com.example.domain.command.impl.SendMessageCommand
import com.example.domain.command.impl.SpotifyMusicCommand
import com.example.domain.command.impl.StudyHelperCommand
import com.example.domain.command.impl.SystemSettingsCommand
import com.example.domain.command.impl.TranslateCommand
import com.example.domain.command.impl.VolumeCommand
import com.example.domain.command.impl.WeatherCommand
import com.example.service.AccessibilityBridge
import com.example.service.NotificationBridge
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.lang.reflect.Proxy
import javax.inject.Provider

/**
 * 60-case fast pure-JVM test suite covering FRIDAY's offline command parser, wake-prefix stripping,
 * Tanglish/Hinglish multilingual normalization, confirmation handling, Voice Match math,
 * and all 25 plugin commands.
 */
class OfflineCommandParserTest {

    private lateinit var parser: OfflineCommandParser
    private lateinit var registry: CommandRegistry
    private lateinit var voiceMatchManager: VoiceMatchManager

    @Before
    fun setUp() {
        val context: Context = object : ContextWrapper(null) {}
        val dao = Proxy.newProxyInstance(
            FridayDao::class.java.classLoader,
            arrayOf(FridayDao::class.java)
        ) { _, method, _ ->
            when {
                method.returnType.name.contains("Flow") -> emptyFlow<Any>()
                method.returnType == List::class.java -> emptyList<Any>()
                method.returnType == java.lang.Long.TYPE -> 0L
                else -> null
            }
        } as FridayDao

        val prefs = FridayPreferencesRepository(context)
        val historyRepo = FridayHistoryRepository(dao)
        val crypto = MemoryCrypto()
        val memoryRepo = FridayMemoryRepository(dao, crypto)
        val reminderRepo = FridayReminderRepository(context, dao)
        val routineRepo = FridayRoutineRepository(dao)
        val notifBridge = NotificationBridge(context)
        val accessBridge = AccessibilityBridge(context)
        val locationHelper = LocationHelper(context)
        val visionProcessor = OnDeviceVisionProcessor()
        val telemetry = FridayTelemetryStore()
        val unusedGeminiProvider = Provider<FridayGeminiBrain> {
            error("Gemini should not be invoked during offline parse() unit tests")
        }

        val flashlight = FlashlightCommand(context)
        val alarmTimer = AlarmTimerCommand(context, prefs)
        lateinit var parserRef: OfflineCommandParser
        val parserProvider = Provider { parserRef }

        val commands = setOf(
            OpenAppCommand(context),
            SpotifyMusicCommand(context),
            CallContactCommand(context, historyRepo, prefs),
            flashlight,
            VolumeCommand(context),
            alarmTimer,
            DeviceStatusCommand(context),
            HelpCommand(),
            SendMessageCommand(context, historyRepo),
            NotificationsCommand(notifBridge),
            MediaControlCommand(notifBridge),
            ReminderCommand(reminderRepo),
            CalendarCommand(context, reminderRepo),
            WeatherCommand(locationHelper),
            NavigationCommand(context, locationHelper),
            PersonalMemoryCommand(memoryRepo, historyRepo),
            ScreenControlCommand(context, accessBridge, unusedGeminiProvider),
            SystemSettingsCommand(context),
            CameraVisionCommand(context),
            TranslateCommand(visionProcessor),
            ClipboardCommand(context),
            RoutineCommand(routineRepo, parserProvider, unusedGeminiProvider),
            FindMyPhoneCommand(context, flashlight),
            StudyHelperCommand(prefs, alarmTimer, unusedGeminiProvider),
            AppAgentCommand(prefs, accessBridge, unusedGeminiProvider, telemetry)
        )

        registry = CommandRegistry(commands)
        parserRef = OfflineCommandParser(registry)
        parser = parserRef
        voiceMatchManager = VoiceMatchManager(context, prefs)
    }

    private fun assertMatchedCommand(input: String, expectedCommandId: String): Map<String, String> {
        val result = parser.parse(input)
        assertTrue(
            "Expected '$input' to match '$expectedCommandId' but got: $result",
            result is ParsedIntent.MatchedCommand && result.match.command.id == expectedCommandId
        )
        return (result as ParsedIntent.MatchedCommand).match.params
    }

    // ━━ 1. Wake Prefix & Registry Integrity (4 tests) ━━
    @Test fun t01_registryHasAll25Commands() {
        assertEquals(25, registry.allCommands.size)
    }

    @Test fun t02_stripOkFridayWakePrefix() {
        assertEquals("open spotify", parser.stripWakePrefix("Ok Friday, open Spotify!", listOf("ok friday")))
    }

    @Test fun t03_stripHeyFridayWakePrefix() {
        assertEquals("turn on flashlight", parser.stripWakePrefix("Hey Friday turn on flashlight", listOf("hey friday")))
    }

    @Test fun t04_stripCustomWakePrefix() {
        assertEquals("what time is it", parser.stripWakePrefix("Jarvis what time is it", listOf("jarvis")))
    }

    // ━━ 2. Interrupts & Confirmations — English, Tanglish & Hinglish (6 tests) ━━
    @Test fun t05_stopSpeakingEnglish() {
        assertEquals(ParsedIntent.StopSpeaking, parser.parse("be quiet"))
    }

    @Test fun t06_stopSpeakingTanglishAndHinglish() {
        assertEquals(ParsedIntent.StopSpeaking, parser.parse("nillu"))
        assertEquals(ParsedIntent.StopSpeaking, parser.parse("ruko"))
    }

    @Test fun t07_confirmYesEnglish() {
        assertEquals(ParsedIntent.ConfirmYes, parser.parse("yes please", awaitingConfirmation = true))
    }

    @Test fun t08_confirmYesTanglishHinglish() {
        assertEquals(ParsedIntent.ConfirmYes, parser.parse("aama", awaitingConfirmation = true))
        assertEquals(ParsedIntent.ConfirmYes, parser.parse("haan", awaitingConfirmation = true))
    }

    @Test fun t09_confirmNoEnglish() {
        assertEquals(ParsedIntent.ConfirmNo, parser.parse("cancel", awaitingConfirmation = true))
    }

    @Test fun t10_confirmNoTanglishHinglish() {
        assertEquals(ParsedIntent.ConfirmNo, parser.parse("illa", awaitingConfirmation = true))
        assertEquals(ParsedIntent.ConfirmNo, parser.parse("nahi", awaitingConfirmation = true))
    }

    // ━━ 3. FuzzyMatcher & Multilingual Tanglish / Hinglish Normalization (8 tests) ━━
    @Test fun t11_fuzzySimilarityExactAndTypo() {
        assertEquals(1.0f, FuzzyMatcher.similarity("instagram", "instagram"), 0.001f)
        assertTrue(FuzzyMatcher.similarity("instagrm", "instagram") > 0.80f)
    }

    @Test fun t12_levenshteinDistance() {
        assertEquals(1, FuzzyMatcher.levenshtein("spotify", "spotfy"))
        assertEquals(0, FuzzyMatcher.levenshtein("friday", "friday"))
    }

    @Test fun t13_tanglishFlashlightOn() {
        val params = assertMatchedCommand("Ok Friday torch podu", "toggle_flashlight")
        assertEquals("on", params["state"])
    }

    @Test fun t14_tanglishFlashlightOff() {
        val params = assertMatchedCommand("torch off pannu", "toggle_flashlight")
        assertEquals("off", params["state"])
    }

    @Test fun t15_hinglishFlashlightOnAndOff() {
        assertEquals("on", assertMatchedCommand("torch chalao", "toggle_flashlight")["state"])
        assertEquals("off", assertMatchedCommand("torch band karo", "toggle_flashlight")["state"])
    }

    @Test fun t16_tanglishTimeQuery() {
        assertMatchedCommand("mani enna", "device_status")
    }

    @Test fun t17_hinglishTimeQuery() {
        assertMatchedCommand("samay kya hai", "device_status")
    }

    @Test fun t18_tanglishAndHinglishOpenAppAndCall() {
        assertEquals("whatsapp", assertMatchedCommand("whatsapp kholo", "open_app")["name"])
        assertEquals("instagram", assertMatchedCommand("instagram open pannu", "open_app")["name"])
        assertEquals("amma", assertMatchedCommand("amma call pannu", "call_contact")["name"])
    }

    // ━━ 4. Apps, Music & Media Controls (7 tests) ━━
    @Test fun t19_openAppStandard() {
        val params = assertMatchedCommand("open Instagram", "open_app")
        assertEquals("instagram", params["name"])
    }

    @Test fun t20_openAppSynonymLaunch() {
        val params = assertMatchedCommand("launch YouTube", "open_app")
        assertEquals("youtube", params["name"])
    }

    @Test fun t21_playMusicSpotifySong() {
        val params = assertMatchedCommand("play Kesariya on Spotify", "play_music")
        assertEquals("spotify", params["app"])
        assertTrue(params["query"]?.contains("kesariya") == true)
    }

    @Test fun t22_playLikedSongs() {
        val params = assertMatchedCommand("play my liked songs on Spotify", "play_music")
        assertEquals("liked", params["type"])
    }

    @Test fun t23_playMusicYouTubeMusic() {
        val params = assertMatchedCommand("play Arijit Singh on YouTube Music", "play_music")
        assertEquals("youtube_music", params["app"])
    }

    @Test fun t24_mediaControlNextAndPause() {
        assertEquals("next", assertMatchedCommand("next song", "media_control")["action"])
        assertEquals("pause", assertMatchedCommand("pause music", "media_control")["action"])
    }

    @Test fun t25_mediaControlNowPlaying() {
        assertEquals("now_playing", assertMatchedCommand("what song is this", "media_control")["action"])
    }

    // ━━ 5. Calls, SMS, WhatsApp & Notifications (6 tests) ━━
    @Test fun t26_callContact() {
        val params = assertMatchedCommand("call Amma", "call_contact")
        assertEquals("amma", params["name"])
    }

    @Test fun t27_sendWhatsAppMessage() {
        val params = assertMatchedCommand("WhatsApp Rahul saying I will be there in 10 minutes", "send_message")
        assertEquals("whatsapp", params["app"])
        assertEquals("rahul", params["contact"])
    }

    @Test fun t28_sendSmsMessage() {
        val params = assertMatchedCommand("send sms to Mom saying reached safely", "send_message")
        assertEquals("sms", params["app"])
        assertEquals("mom", params["contact"])
    }

    @Test fun t29_readNotifications() {
        assertMatchedCommand("read my notifications", "notifications")
    }

    @Test fun t30_readAppNotifications() {
        val params = assertMatchedCommand("read WhatsApp notifications", "notifications")
        assertEquals("whatsapp", params["app"])
    }

    @Test fun t31_replyNotification() {
        val params = assertMatchedCommand("reply okay coming now", "notifications")
        assertEquals("reply", params["action"])
        assertEquals("okay coming now", params["text"])
    }

    // ━━ 6. Flashlight, Volume, Alarms, Timers & Device Status (9 tests) ━━
    @Test fun t32_flashlightOnAndOff() {
        assertEquals("on", assertMatchedCommand("turn on flashlight", "toggle_flashlight")["state"])
        assertEquals("off", assertMatchedCommand("turn off torch", "toggle_flashlight")["state"])
    }

    @Test fun t33_volumePercentage() {
        val params = assertMatchedCommand("set volume to 65%", "set_volume")
        assertEquals("65", params["level"])
    }

    @Test fun t34_volumeUpAndMute() {
        assertEquals("up", assertMatchedCommand("volume up", "set_volume")["level"])
        assertEquals("mute", assertMatchedCommand("mute volume", "set_volume")["level"])
    }

    @Test fun t35_setAlarm() {
        assertMatchedCommand("set an alarm for 6:30 am", "alarm_timer")
    }

    @Test fun t36_setTimer() {
        assertMatchedCommand("set a timer for 10 minutes", "alarm_timer")
    }

    @Test fun t37_deviceTimeAndDate() {
        assertMatchedCommand("what time is it", "device_status")
        assertMatchedCommand("what is today's date", "device_status")
    }

    @Test fun t38_deviceBatteryAndStorage() {
        assertMatchedCommand("check battery level", "device_status")
        assertMatchedCommand("how much storage is left", "device_status")
    }

    @Test fun t39_offlineMath() {
        assertMatchedCommand("calculate 25 * 4", "device_status")
    }

    @Test fun t40_helpThingsToSay() {
        assertMatchedCommand("what can you do", "help_guide")
    }

    // ━━ 7. Reminders, Calendar, Weather, Navigation & Memory (8 tests) ━━
    @Test fun t41_createReminder() {
        val params = assertMatchedCommand("remind me to drink water in 30 minutes", "create_reminder")
        assertTrue(params["text"]?.contains("drink water") == true)
    }

    @Test fun t42_listReminders() {
        assertMatchedCommand("show my reminders", "create_reminder")
    }

    @Test fun t43_calendarWhatsMyDay() {
        assertMatchedCommand("what's my day", "calendar")
    }

    @Test fun t44_weatherNowAndCity() {
        assertMatchedCommand("what is the weather", "get_weather")
        val cityParams = assertMatchedCommand("weather in Chennai", "get_weather")
        assertEquals("chennai", cityParams["location"])
    }

    @Test fun t45_navigateDestination() {
        val params = assertMatchedCommand("navigate to Chennai Airport", "navigation")
        assertTrue(params["query"]?.contains("chennai airport") == true)
    }

    @Test fun t46_searchNearby() {
        val params = assertMatchedCommand("find coffee shops near me", "navigation")
        assertEquals("search_nearby", params["action"])
    }

    @Test fun t47_rememberFact() {
        val params = assertMatchedCommand("remember that my bike parking is B2 pillar 14", "personal_memory")
        assertEquals("remember", params["action"])
        assertTrue(params["fact_or_query"]?.contains("pillar 14") == true)
    }

    @Test fun t48_recallFact() {
        val params = assertMatchedCommand("what do you remember about parking", "personal_memory")
        assertEquals("recall", params["action"])
    }

    // ━━ 8. Screen Control, System Settings, Camera, Translate & Clipboard (7 tests) ━━
    @Test fun t49_screenReadAndExplain() {
        assertMatchedCommand("read this screen", "screen_control")
        assertMatchedCommand("explain this screen", "screen_control")
    }

    @Test fun t50_screenTapScrollAndGlobalActions() {
        assertEquals("send", assertMatchedCommand("tap Send", "screen_control")["target_or_question"])
        assertEquals("down", assertMatchedCommand("scroll down", "screen_control")["target_or_question"])
        assertMatchedCommand("go back", "screen_control")
        assertMatchedCommand("take a screenshot", "screen_control")
        assertMatchedCommand("lock screen", "screen_control")
    }

    @Test fun t51_systemBrightnessAndDnd() {
        assertMatchedCommand("set brightness to 40%", "system_settings")
        assertMatchedCommand("turn on do not disturb", "system_settings")
        assertMatchedCommand("turn on wifi", "system_settings")
    }

    @Test fun t52_cameraVisionOcrQrAndSelfie() {
        assertMatchedCommand("scan qr code", "camera_vision")
        assertMatchedCommand("read this text", "camera_vision")
        assertMatchedCommand("take a selfie in 3 seconds", "camera_vision")
    }

    @Test fun t53_translateOffline() {
        val params = assertMatchedCommand("translate hello friend to tamil", "translate")
        assertEquals("tamil", params["language"])
    }

    @Test fun t54_clipboardCopyAndRead() {
        assertMatchedCommand("copy hello world to clipboard", "clipboard")
        assertMatchedCommand("read my clipboard", "clipboard")
    }

    // ━━ 9. Phase 4 & 5: Routines, Find My Phone, Study Helper, App Agent & Gemini Fallback (6 tests) ━━
    @Test fun t55_routinesStarterAndCustom() {
        assertEquals("good morning", assertMatchedCommand("good morning", "run_routine")["name"])
        assertEquals("study mode", assertMatchedCommand("start study mode", "run_routine")["name"])
        assertEquals("gym mode", assertMatchedCommand("run routine gym mode", "run_routine")["name"])
    }

    @Test fun t56_findMyPhone() {
        assertEquals("start", assertMatchedCommand("where is my phone", "find_my_phone")["action"])
        assertEquals("start", assertMatchedCommand("find my phone", "find_my_phone")["action"])
    }

    @Test fun t57_studyHelperPomodoroAndQuiz() {
        assertEquals("pomodoro", assertMatchedCommand("start pomodoro", "study_helper")["mode"])
        assertEquals("quiz", assertMatchedCommand("quiz me on organic chemistry", "study_helper")["mode"])
        assertEquals("flashcards", assertMatchedCommand("give me flashcards for World War 2", "study_helper")["mode"])
    }

    @Test fun t58_appAgentCommand() {
        val params = assertMatchedCommand("agent search for wireless earbuds", "app_agent")
        assertEquals("search for wireless earbuds", params["goal"])
    }

    @Test fun t59_complexOpenEndedQuestionFallsBackToGemini() {
        val result = parser.parse("why is the sky blue during sunset and orange at dusk")
        assertTrue("Expected complex question to fall through to Gemini, got $result", result is ParsedIntent.Unmatched)
    }

    @Test fun t60_voiceMatchCosineSimilarityDistinguishesProfiles() {
        val userVoice = floatArrayOf(0.45f, 0.18f, 0.35f, 0.25f, 0.22f)
        val sameSpeaker = floatArrayOf(0.47f, 0.19f, 0.36f, 0.26f, 0.21f)
        val differentSpeaker = floatArrayOf(0.85f, 0.75f, 0.92f, 0.10f, 0.80f)

        val sameScore = voiceMatchManager.cosineSimilarity(userVoice, sameSpeaker)
        val diffScore = voiceMatchManager.cosineSimilarity(userVoice, differentSpeaker)

        assertTrue("Same speaker score ($sameScore) should be >= 0.90", sameScore >= 0.90f)
        assertTrue("Same speaker ($sameScore) should score higher than different speaker ($diffScore)", sameScore > diffScore + 0.15f)
    }
}
