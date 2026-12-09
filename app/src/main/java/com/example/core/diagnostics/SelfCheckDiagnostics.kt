package com.example.core.diagnostics

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.core.ai.FridayGeminiBrain
import com.example.core.voice.FridaySttManager
import com.example.core.voice.FridayTtsManager
import com.example.core.voice.VoskWakeWordEngine
import com.example.domain.command.impl.FlashlightCommand
import com.example.service.AccessibilityBridge
import com.example.service.NotificationBridge
import com.google.firebase.FirebaseApp
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

enum class FixActionType {
    NONE,
    REQUEST_PERMISSION,
    START_LISTENER_SERVICE,
    OPEN_BATTERY_SETTINGS,
    OPEN_NOTIFICATION_LISTENER_SETTINGS,
    OPEN_ACCESSIBILITY_SETTINGS,
    OPEN_OVERLAY_SETTINGS,
    OPEN_WRITE_SETTINGS,
    OPEN_DND_SETTINGS,
    OPEN_ASSISTANT_SETTINGS,
    IMPORT_VOSK_MODEL,
    OPEN_APP_SETTINGS
}

data class SelfCheckItem(
    val id: String,
    val title: String,
    val detail: String,
    val isHealthy: Boolean,
    val isOptional: Boolean = false,
    val fixLabel: String = "Fix",
    val fixAction: FixActionType = FixActionType.NONE,
    val permissionName: String? = null
)

data class OemBatteryGuide(
    val brand: String,
    val steps: String,
    val isCurrentDevice: Boolean
)

@Singleton
class SelfCheckDiagnostics @Inject constructor(
    @ApplicationContext private val context: Context,
    private val voskEngine: VoskWakeWordEngine,
    private val sttManager: FridaySttManager,
    private val ttsManager: FridayTtsManager,
    private val flashlightCommand: FlashlightCommand,
    private val notificationBridge: NotificationBridge,
    private val accessibilityBridge: AccessibilityBridge,
    private val geminiBrain: FridayGeminiBrain
) {
    fun runChecks(serviceRunning: Boolean): List<SelfCheckItem> {
        val items = mutableListOf<SelfCheckItem>()

        // 1. Microphone
        val hasMic = hasPermission(Manifest.permission.RECORD_AUDIO)
        items.add(
            SelfCheckItem(
                id = "mic",
                title = "Microphone Access",
                detail = if (hasMic) "Granted — wake word and voice capture enabled" else "Required for 'Ok Friday' wake word and voice commands",
                isHealthy = hasMic,
                fixLabel = "Allow Mic",
                fixAction = if (hasMic) FixActionType.NONE else FixActionType.REQUEST_PERMISSION,
                permissionName = Manifest.permission.RECORD_AUDIO
            )
        )

        // 2. Listener Foreground Service
        items.add(
            SelfCheckItem(
                id = "listener_service",
                title = "24/7 Listener Service",
                detail = if (serviceRunning) "Active foreground microphone service running" else "Stopped — start it for hands-free 'Ok Friday' detection",
                isHealthy = serviceRunning,
                fixLabel = "Start",
                fixAction = if (serviceRunning) FixActionType.NONE else FixActionType.START_LISTENER_SERVICE
            )
        )

        // 3. Gemini AI Brain & Connectivity
        val firebaseInitialized = FirebaseApp.getApps(context).isNotEmpty()
        val online = geminiBrain.isOnline()
        items.add(
            SelfCheckItem(
                id = "gemini_brain",
                title = "Gemini Cloud Brain",
                detail = when {
                    firebaseInitialized && online -> "Online — Firebase AI Logic & multi-step function calling ready"
                    firebaseInitialized && !online -> "Device offline — instant offline commands active; Gemini resumes when back online"
                    else -> "Firebase AI Logic initializing — restart app if issue persists"
                },
                isHealthy = firebaseInitialized && online,
                isOptional = firebaseInitialized && !online,
                fixAction = FixActionType.NONE
            )
        )

        // 4. Wake Word Engine
        val voskReady = voskEngine.isAvailable()
        val sttAvailable = sttManager.isOnDeviceAvailable() || sttManager.isStandardAvailable()
        items.add(
            SelfCheckItem(
                id = "wake_engine",
                title = "Wake Word Engine",
                detail = when {
                    voskReady -> "Vosk offline acoustic model installed and ready"
                    sttAvailable -> "Using Android On-Device STT wake fallback (optional: import Vosk ZIP for ultra-low power)"
                    else -> "No speech engine detected — import a Vosk offline model ZIP"
                },
                isHealthy = voskReady || sttAvailable,
                isOptional = sttAvailable && !voskReady,
                fixLabel = "Import Vosk",
                fixAction = if (voskReady) FixActionType.NONE else FixActionType.IMPORT_VOSK_MODEL
            )
        )

        // 5. Accessibility Screen Control (Phase 3)
        val hasAccessibility = accessibilityBridge.isAccessibilityEnabled()
        items.add(
            SelfCheckItem(
                id = "accessibility",
                title = "Accessibility Screen Control",
                detail = if (hasAccessibility) {
                    "Enabled — read/explain screen, tap by voice, scroll, screenshot & lock active"
                } else {
                    "Enable Friday Screen Control to read/explain screens, tap buttons, scroll, and lock phone"
                },
                isHealthy = hasAccessibility,
                fixLabel = "Enable",
                fixAction = if (hasAccessibility) FixActionType.NONE else FixActionType.OPEN_ACCESSIBILITY_SETTINGS
            )
        )

        // 6. Camera Vision & ML Kit (Phase 3)
        val hasCamera = hasPermission(Manifest.permission.CAMERA)
        items.add(
            SelfCheckItem(
                id = "camera",
                title = "Camera (OCR, QR & Selfies)",
                detail = if (hasCamera) "Granted — Friday Vision OCR, QR scanner, and selfies ready" else "Allow Camera for OCR reading, QR scan, and hands-free selfies",
                isHealthy = hasCamera,
                isOptional = true,
                fixLabel = "Allow",
                fixAction = if (hasCamera) FixActionType.NONE else FixActionType.REQUEST_PERMISSION,
                permissionName = Manifest.permission.CAMERA
            )
        )

        // 7. Floating Bubble Overlay (Phase 3)
        val canOverlay = Settings.canDrawOverlays(context)
        items.add(
            SelfCheckItem(
                id = "overlay_bubble",
                title = "Floating Orb Bubble",
                detail = if (canOverlay) "Allowed — enable the floating Friday orb in Settings" else "Optional — allow Display over other apps to show a floating Friday bubble",
                isHealthy = canOverlay,
                isOptional = true,
                fixLabel = "Allow",
                fixAction = if (canOverlay) FixActionType.NONE else FixActionType.OPEN_OVERLAY_SETTINGS
            )
        )

        // 8. Brightness & Auto-Rotate (Write Settings)
        val canWriteSettings = Settings.System.canWrite(context)
        items.add(
            SelfCheckItem(
                id = "write_settings",
                title = "Brightness & Auto-Rotate Control",
                detail = if (canWriteSettings) "Allowed — voice brightness & auto-rotate control enabled" else "Optional — allow Modify System Settings for direct brightness control",
                isHealthy = canWriteSettings,
                isOptional = true,
                fixLabel = "Allow",
                fixAction = if (canWriteSettings) FixActionType.NONE else FixActionType.OPEN_WRITE_SETTINGS
            )
        )

        // 9. Do Not Disturb Access
        val nm = context.getSystemService(NotificationManager::class.java)
        val hasDnd = nm?.isNotificationPolicyAccessGranted ?: false
        items.add(
            SelfCheckItem(
                id = "dnd_policy",
                title = "Do Not Disturb & Silent Mode",
                detail = if (hasDnd) "Allowed — Friday can toggle DND and silent mode hands-free" else "Optional — allow DND access to toggle silent/DND by voice",
                isHealthy = hasDnd,
                isOptional = true,
                fixLabel = "Allow",
                fixAction = if (hasDnd) FixActionType.NONE else FixActionType.OPEN_DND_SETTINGS
            )
        )

        // 10. Default Digital Assistant Role
        val defaultAssistant = Settings.Secure.getString(context.contentResolver, "assistant").orEmpty()
        val isDefaultAssistant = defaultAssistant.contains(context.packageName)
        items.add(
            SelfCheckItem(
                id = "default_assistant",
                title = "Default Digital Assistant Role",
                detail = if (isDefaultAssistant) "Friday is set as your phone's default assistant!" else "Optional — set Friday as your Default Digital Assistant to wake via power/home gesture",
                isHealthy = isDefaultAssistant,
                isOptional = true,
                fixLabel = "Set Default",
                fixAction = if (isDefaultAssistant) FixActionType.NONE else FixActionType.OPEN_ASSISTANT_SETTINGS
            )
        )

        // 11. Notification Listener (Read/Reply Notifications + Universal Media Control)
        val hasNotifAccess = notificationBridge.isNotificationAccessEnabled()
        items.add(
            SelfCheckItem(
                id = "notification_listener",
                title = "Notification & Media Access",
                detail = if (hasNotifAccess) {
                    "Enabled — Friday can read/reply to WhatsApp/SMS notifications and detect 'What song is this?'"
                } else {
                    "Enable Friday in Notification Access to read & reply to messages and control all media apps"
                },
                isHealthy = hasNotifAccess,
                fixLabel = "Enable",
                fixAction = if (hasNotifAccess) FixActionType.NONE else FixActionType.OPEN_NOTIFICATION_LISTENER_SETTINGS
            )
        )

        // 6. Notifications Posting (Android 13+)
        val hasNotif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            hasPermission(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            true
        }
        items.add(
            SelfCheckItem(
                id = "notifications",
                title = "Post Notifications",
                detail = if (hasNotif) "Allowed — persistent listening indicator and reminders active" else "Needed on Android 13+ for reminder alerts and always-on service",
                isHealthy = hasNotif,
                fixLabel = "Allow",
                fixAction = if (hasNotif) FixActionType.NONE else FixActionType.REQUEST_PERMISSION,
                permissionName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    Manifest.permission.POST_NOTIFICATIONS
                } else {
                    null
                }
            )
        )

        // 7. Contacts
        val hasContacts = hasPermission(Manifest.permission.READ_CONTACTS)
        items.add(
            SelfCheckItem(
                id = "contacts",
                title = "Contacts Access",
                detail = if (hasContacts) "Granted — Friday can call or message contacts by name" else "Needed to call or text contacts like 'Call Amma' or 'WhatsApp Rahul'",
                isHealthy = hasContacts,
                fixLabel = "Allow",
                fixAction = if (hasContacts) FixActionType.NONE else FixActionType.REQUEST_PERMISSION,
                permissionName = Manifest.permission.READ_CONTACTS
            )
        )

        // 8. Direct Phone Calls
        val hasCall = hasPermission(Manifest.permission.CALL_PHONE)
        items.add(
            SelfCheckItem(
                id = "phone_call",
                title = "Direct Phone Calls",
                detail = if (hasCall) "Granted — Friday can place confirmed calls hands-free" else "Without this, Friday opens the dialer instead of calling directly",
                isHealthy = hasCall,
                isOptional = true,
                fixLabel = "Allow",
                fixAction = if (hasCall) FixActionType.NONE else FixActionType.REQUEST_PERMISSION,
                permissionName = Manifest.permission.CALL_PHONE
            )
        )

        // 9. SMS Messaging
        val hasSms = hasPermission(Manifest.permission.SEND_SMS)
        items.add(
            SelfCheckItem(
                id = "send_sms",
                title = "Direct SMS Sending",
                detail = if (hasSms) "Granted — confirmed SMS messages send hands-free" else "Optional — without it, Friday opens your SMS app pre-filled",
                isHealthy = hasSms,
                isOptional = true,
                fixLabel = "Allow",
                fixAction = if (hasSms) FixActionType.NONE else FixActionType.REQUEST_PERMISSION,
                permissionName = Manifest.permission.SEND_SMS
            )
        )

        // 10. Location (Weather & Where am I)
        val hasLocation = hasPermission(Manifest.permission.ACCESS_FINE_LOCATION) ||
            hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
        items.add(
            SelfCheckItem(
                id = "location",
                title = "Location (Weather & Maps)",
                detail = if (hasLocation) "Granted — local weather and 'Where am I' enabled" else "Needed for local GPS weather and 'Where am I' lookups",
                isHealthy = hasLocation,
                isOptional = true,
                fixLabel = "Allow",
                fixAction = if (hasLocation) FixActionType.NONE else FixActionType.REQUEST_PERMISSION,
                permissionName = Manifest.permission.ACCESS_FINE_LOCATION
            )
        )

        // 11. Calendar
        val hasCalendar = hasPermission(Manifest.permission.READ_CALENDAR) &&
            hasPermission(Manifest.permission.WRITE_CALENDAR)
        items.add(
            SelfCheckItem(
                id = "calendar",
                title = "Calendar Access",
                detail = if (hasCalendar) "Granted — 'What's my day' and adding events work hands-free" else "Allow Calendar access so Friday can read your schedule and add events",
                isHealthy = hasCalendar,
                isOptional = true,
                fixLabel = "Allow",
                fixAction = if (hasCalendar) FixActionType.NONE else FixActionType.REQUEST_PERMISSION,
                permissionName = Manifest.permission.WRITE_CALENDAR
            )
        )

        // 12. Battery Optimization Exemption
        val pm = context.getSystemService(PowerManager::class.java)
        val ignoringBatteryOpt = pm?.isIgnoringBatteryOptimizations(context.packageName) ?: false
        items.add(
            SelfCheckItem(
                id = "battery_opt",
                title = "Unrestricted Background Battery",
                detail = if (ignoringBatteryOpt) "Unrestricted — OS won't kill Friday in the background" else "Restricted — Android may pause wake word when screen is off",
                isHealthy = ignoringBatteryOpt,
                fixLabel = "Fix",
                fixAction = if (ignoringBatteryOpt) FixActionType.NONE else FixActionType.OPEN_BATTERY_SETTINGS
            )
        )

        // 13. Speech Recognition & TTS
        val ttsReady = ttsManager.isReady.value
        items.add(
            SelfCheckItem(
                id = "tts_stt",
                title = "Voice Engine (STT & TTS)",
                detail = buildString {
                    append(if (sttManager.isOnDeviceAvailable()) "On-device STT ready" else if (sttAvailable) "System STT ready" else "STT missing")
                    append(" · ")
                    append(if (ttsReady) "TTS voice active" else "TTS initializing")
                },
                isHealthy = sttAvailable && ttsReady,
                fixLabel = "Settings",
                fixAction = if (sttAvailable && ttsReady) FixActionType.NONE else FixActionType.OPEN_APP_SETTINGS
            )
        )

        // 14. Flashlight Hardware
        val hasFlash = flashlightCommand.hasFlashHardware()
        items.add(
            SelfCheckItem(
                id = "flashlight",
                title = "Flashlight Hardware",
                detail = if (hasFlash) "Camera flash detected and ready" else "No camera LED flash detected on this device",
                isHealthy = hasFlash,
                isOptional = true,
                fixAction = FixActionType.NONE
            )
        )

        return items
    }

    fun getBatteryGuides(): List<OemBatteryGuide> {
        val mfg = Build.MANUFACTURER.lowercase()
        val guides = listOf(
            OemBatteryGuide(
                brand = "Samsung (One UI)",
                steps = "Settings -> Apps -> Friday -> Battery -> Unrestricted. Also add Friday to Settings -> Battery -> Background usage limits -> Never auto sleeping apps.",
                isCurrentDevice = mfg.contains("samsung")
            ),
            OemBatteryGuide(
                brand = "Xiaomi / Redmi / POCO (MIUI / HyperOS)",
                steps = "Settings -> Apps -> Manage apps -> Friday -> Enable Autostart, set Battery saver to No restrictions, and lock Friday in Recent Apps.",
                isCurrentDevice = mfg.contains("xiaomi") || mfg.contains("redmi") || mfg.contains("poco")
            ),
            OemBatteryGuide(
                brand = "OnePlus (OxygenOS)",
                steps = "Settings -> Apps -> App management -> Friday -> Battery usage -> Allow background activity & Allow foreground activity.",
                isCurrentDevice = mfg.contains("oneplus")
            ),
            OemBatteryGuide(
                brand = "Vivo / iQOO (FuntouchOS)",
                steps = "Settings -> Battery -> Background power consumption management -> Friday -> Don't restrict background power usage. Enable Autostart in iManager.",
                isCurrentDevice = mfg.contains("vivo") || mfg.contains("iqoo")
            ),
            OemBatteryGuide(
                brand = "Oppo / Realme (ColorOS / Realme UI)",
                steps = "Settings -> Apps -> App management -> Friday -> Battery usage -> Enable Allow background activity & Allow auto-launch.",
                isCurrentDevice = mfg.contains("oppo") || mfg.contains("realme")
            ),
            OemBatteryGuide(
                brand = "Pixel / Stock Android",
                steps = "Settings -> Apps -> Friday -> App battery usage -> Allow background usage -> Unrestricted.",
                isCurrentDevice = mfg.contains("google")
            )
        )
        return guides.sortedByDescending { it.isCurrentDevice }
    }

    fun hasPermission(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }
}
