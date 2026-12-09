package com.example.domain.command.impl

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.example.domain.command.CommandCategory
import com.example.domain.command.CommandMatch
import com.example.domain.command.CommandResult
import com.example.domain.command.FridayCommand
import com.example.domain.command.ToolDescriptor
import com.example.domain.command.ToolParameterSpec
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Controls device settings directly where Android permits (brightness, DND, silent/vibrate/ring,
 * auto-rotate) and opens the exact OS Settings Panel with spoken guidance for OS-restricted toggles
 * (Wi-Fi, Bluetooth, mobile data, hotspot, location, airplane mode).
 */
@Singleton
class SystemSettingsCommand @Inject constructor(
    @ApplicationContext private val context: Context
) : FridayCommand {

    override val id: String = "system_settings"
    override val displayName: String = "Brightness, DND & System Toggles"
    override val category: CommandCategory = CommandCategory.SYSTEM
    override val priority: Int = 88

    override val keywords: List<String> = listOf(
        "brightness", "do not disturb", "dnd", "silent mode", "vibrate mode", "ring mode",
        "auto rotate", "wifi", "wi fi", "bluetooth", "mobile data", "hotspot", "location", "airplane"
    )

    override val examplePhrases: List<String> = listOf(
        "Set brightness to 70%",
        "Turn on Do Not Disturb",
        "Put phone on silent",
        "Enable vibrate mode",
        "Turn on auto rotate",
        "Turn on Wi-Fi",
        "Open Bluetooth settings"
    )

    override val toolDescriptor: ToolDescriptor = ToolDescriptor(
        name = "control_system_setting",
        description = "Adjust screen brightness, Do Not Disturb, silent/vibrate/ring mode, auto-rotate, or open quick toggle panels for Wi-Fi, Bluetooth, mobile data, hotspot, location, or airplane mode.",
        parameters = listOf(
            ToolParameterSpec(
                name = "setting",
                type = "string",
                description = "One of: brightness, dnd, silent, vibrate, ring, auto_rotate, wifi, bluetooth, mobile_data, hotspot, location, airplane"
            ),
            ToolParameterSpec(
                name = "value",
                type = "string",
                description = "on, off, or brightness level 0-100 / up / down / max / min",
                required = false
            )
        )
    )

    override fun parse(normalizedInput: String, rawInput: String): CommandMatch? {
        // Brightness
        if (normalizedInput.contains("brightness")) {
            val pct = Regex("(\\d{1,3})").find(normalizedInput)?.groupValues?.get(1)
            val value = when {
                pct != null -> pct
                normalizedInput.contains("max") || normalizedInput.contains("full") -> "100"
                normalizedInput.contains("min") || normalizedInput.contains("lowest") -> "10"
                normalizedInput.contains("half") || normalizedInput.contains("medium") -> "50"
                normalizedInput.contains("up") || normalizedInput.contains("increase") || normalizedInput.contains("higher") -> "up"
                normalizedInput.contains("down") || normalizedInput.contains("decrease") || normalizedInput.contains("lower") -> "down"
                else -> "50"
            }
            return CommandMatch(this, mapOf("setting" to "brightness", "value" to value), 0.93f, "Brightness -> $value")
        }

        // Do Not Disturb
        if (normalizedInput.contains("do not disturb") || normalizedInput.contains(" dnd") || normalizedInput.startsWith("dnd")) {
            val state = if (normalizedInput.contains("off") || normalizedInput.contains("disable")) "off" else "on"
            return CommandMatch(this, mapOf("setting" to "dnd", "value" to state), 0.93f, "DND -> $state")
        }

        // Silent / Vibrate / Ring
        if (normalizedInput.contains("silent mode") || normalizedInput.contains("put phone on silent") || normalizedInput == "silent") {
            return CommandMatch(this, mapOf("setting" to "silent", "value" to "on"), 0.92f, "Silent mode")
        }
        if (normalizedInput.contains("vibrate mode") || normalizedInput.contains("put phone on vibrate")) {
            return CommandMatch(this, mapOf("setting" to "vibrate", "value" to "on"), 0.92f, "Vibrate mode")
        }
        if (normalizedInput.contains("ring mode") || normalizedInput.contains("normal mode") || normalizedInput.contains("unmute ringer")) {
            return CommandMatch(this, mapOf("setting" to "ring", "value" to "on"), 0.91f, "Normal ring mode")
        }

        // Auto-rotate
        if (normalizedInput.contains("auto rotate") || normalizedInput.contains("screen rotation")) {
            val state = if (normalizedInput.contains("off") || normalizedInput.contains("disable") || normalizedInput.contains("lock")) "off" else "on"
            return CommandMatch(this, mapOf("setting" to "auto_rotate", "value" to state), 0.91f, "Auto-rotate -> $state")
        }

        // OS-panel system toggles
        val togglePrefix = normalizedInput.startsWith("turn ") || normalizedInput.startsWith("toggle ") ||
            normalizedInput.startsWith("enable ") || normalizedInput.startsWith("disable ") ||
            normalizedInput.startsWith("open ") || normalizedInput.startsWith("switch ")
        if (togglePrefix) {
            val state = if (normalizedInput.contains("off") || normalizedInput.contains("disable")) "off" else "on"
            val target = when {
                normalizedInput.contains("wi fi") || normalizedInput.contains("wifi") -> "wifi"
                normalizedInput.contains("bluetooth") -> "bluetooth"
                normalizedInput.contains("mobile data") || normalizedInput.contains("cellular") -> "mobile_data"
                normalizedInput.contains("hotspot") || normalizedInput.contains("tethering") -> "hotspot"
                normalizedInput.contains("location") || normalizedInput.contains("gps") -> "location"
                normalizedInput.contains("airplane") || normalizedInput.contains("flight mode") -> "airplane"
                else -> null
            }
            if (target != null) {
                return CommandMatch(this, mapOf("setting" to target, "value" to state), 0.90f, "Toggle $target -> $state")
            }
        }

        return null
    }

    override suspend fun execute(params: Map<String, String>, userName: String): CommandResult {
        val setting = params["setting"]?.lowercase()?.trim().orEmpty()
        val value = params["value"]?.lowercase()?.trim().orEmpty()

        return when (setting) {
            "brightness" -> handleBrightness(value, userName)
            "dnd" -> handleDnd(value != "off", userName)
            "silent" -> handleRinger(AudioManager.RINGER_MODE_SILENT, "Phone set to silent mode, $userName.")
            "vibrate" -> handleRinger(AudioManager.RINGER_MODE_VIBRATE, "Phone set to vibrate mode, $userName.")
            "ring" -> handleRinger(AudioManager.RINGER_MODE_NORMAL, "Ringer set to normal mode, $userName.")
            "auto_rotate" -> handleAutoRotate(value != "off", userName)
            "wifi" -> openPanel(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.Panel.ACTION_INTERNET_CONNECTIVITY
                else Settings.ACTION_WIFI_SETTINGS,
                "Wi-Fi",
                value
            )
            "bluetooth" -> openPanel(Settings.ACTION_BLUETOOTH_SETTINGS, "Bluetooth", value)
            "mobile_data" -> openPanel(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.Panel.ACTION_INTERNET_CONNECTIVITY
                else Settings.ACTION_DATA_ROAMING_SETTINGS,
                "Mobile Data",
                value
            )
            "hotspot" -> openPanel(Settings.ACTION_WIRELESS_SETTINGS, "Hotspot", value)
            "location" -> openPanel(Settings.ACTION_LOCATION_SOURCE_SETTINGS, "Location", value)
            "airplane" -> openPanel(Settings.ACTION_AIRPLANE_MODE_SETTINGS, "Airplane Mode", value)
            else -> CommandResult.Error("Tell me which setting you'd like to adjust, $userName.", id)
        }
    }

    private fun handleBrightness(value: String, userName: String): CommandResult {
        if (!Settings.System.canWrite(context)) {
            val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(intent) }
            return CommandResult.Error(
                spokenResponse = "Please allow Modify System Settings for Friday so I can adjust brightness, $userName — I opened that screen for you.",
                commandId = id
            )
        }

        val resolver = context.contentResolver
        val current = runCatching {
            Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS)
        }.getOrDefault(128)

        val targetInt = when (value) {
            "up" -> (current + 51).coerceIn(15, 255)
            "down" -> (current - 51).coerceIn(15, 255)
            else -> {
                val pct = value.toIntOrNull()?.coerceIn(5, 100) ?: 50
                (pct * 255 / 100).coerceIn(15, 255)
            }
        }

        Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, targetInt)
        val pctShown = (targetInt * 100 / 255).coerceIn(5, 100)
        return CommandResult.Success("Brightness set to $pctShown percent, $userName.", commandId = id)
    }

    private fun handleDnd(enable: Boolean, userName: String): CommandResult {
        val nm = context.getSystemService(NotificationManager::class.java)
            ?: return CommandResult.Error("Notification service unavailable.", id)

        if (!nm.isNotificationPolicyAccessGranted) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            return CommandResult.Error(
                spokenResponse = "Allow Do Not Disturb access for Friday first, $userName — I just opened it.",
                commandId = id
            )
        }

        nm.setInterruptionFilter(
            if (enable) NotificationManager.INTERRUPTION_FILTER_PRIORITY
            else NotificationManager.INTERRUPTION_FILTER_ALL
        )
        return CommandResult.Success(
            spokenResponse = if (enable) "Do Not Disturb is on, $userName." else "Do Not Disturb is off, $userName.",
            commandId = id
        )
    }

    private fun handleRinger(mode: Int, successMsg: String): CommandResult {
        val am = context.getSystemService(AudioManager::class.java)
            ?: return CommandResult.Error("Audio manager unavailable.", id)
        val nm = context.getSystemService(NotificationManager::class.java)
        if (mode == AudioManager.RINGER_MODE_SILENT && nm != null && !nm.isNotificationPolicyAccessGranted) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            return CommandResult.Error("Allow Do Not Disturb access for Friday to toggle silent mode.", id)
        }
        return runCatching {
            am.ringerMode = mode
            CommandResult.Success(successMsg, commandId = id)
        }.getOrElse {
            CommandResult.Error("Couldn't change ringer mode: ${it.localizedMessage}", id)
        }
    }

    private fun handleAutoRotate(enable: Boolean, userName: String): CommandResult {
        if (!Settings.System.canWrite(context)) {
            val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(intent) }
            return CommandResult.Error("Please allow Modify System Settings so I can toggle auto-rotate, $userName.", id)
        }
        Settings.System.putInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, if (enable) 1 else 0)
        return CommandResult.Success(
            if (enable) "Auto-rotate is on, $userName." else "Auto-rotate is off, $userName.",
            commandId = id
        )
    }

    private fun openPanel(action: String, label: String, desiredState: String): CommandResult {
        val started = runCatching {
            context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
        if (!started) {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        val verb = if (desiredState == "off") "off" else "on"
        return CommandResult.Success(
            spokenResponse = "Opened $label settings — tap to turn it $verb.",
            commandId = id
        )
    }
}
