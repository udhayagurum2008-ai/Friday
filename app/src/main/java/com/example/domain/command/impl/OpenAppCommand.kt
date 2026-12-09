package com.example.domain.command.impl

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import com.example.domain.command.CommandCategory
import com.example.domain.command.CommandMatch
import com.example.domain.command.CommandResult
import com.example.domain.command.FridayCommand
import com.example.domain.command.FuzzyMatcher
import com.example.domain.command.ToolDescriptor
import com.example.domain.command.ToolParameterSpec
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class OpenAppCommand @Inject constructor(
    @ApplicationContext private val context: Context
) : FridayCommand {

    override val id: String = "open_app"
    override val displayName: String = "Open Apps"
    override val category: CommandCategory = CommandCategory.APPS
    override val priority: Int = 70

    override val keywords: List<String> = listOf(
        "open", "launch", "start", "app settings", "app info"
    )

    override val examplePhrases: List<String> = listOf(
        "Open Instagram",
        "Open Insta",
        "Launch Spotify",
        "Open WhatsApp settings"
    )

    override val toolDescriptor: ToolDescriptor = ToolDescriptor(
        name = "open_app",
        description = "Open an installed Android app by name or nickname, or open its system settings page.",
        parameters = listOf(
            ToolParameterSpec("name", "string", "App name or nickname such as Instagram, insta, Spotify, YouTube"),
            ToolParameterSpec("open_settings", "boolean", "If true, open the app's Android settings page instead of launching it", required = false)
        )
    )

    private val appNicknames = mapOf(
        "insta" to "instagram",
        "ig" to "instagram",
        "yt" to "youtube",
        "ytm" to "yt music",
        "yt music" to "yt music",
        "youtube music" to "yt music",
        "wa" to "whatsapp",
        "whats app" to "whatsapp",
        "tg" to "telegram",
        "snap" to "snapchat",
        "spot" to "spotify",
        "calc" to "calculator",
        "cam" to "camera",
        "gpay" to "google pay",
        "google maps" to "maps",
        "gmaps" to "maps",
        "mail" to "gmail",
        "dialer" to "phone",
        "sms" to "messages",
        "twitter" to "x",
        "fb" to "facebook",
        "playstore" to "play store",
        "prime" to "prime video"
    )

    private val openSettingsRegex = Regex(
        "^(?:open|show|go to)\\s+(.+?)\\s+(?:app\\s+)?(?:settings|info)$"
    )
    private val openAppRegex = Regex(
        "^(?:open|launch|start|run)\\s+(?:the\\s+)?(.+?)(?:\\s+app)?$"
    )

    override fun parse(normalizedInput: String, rawInput: String): CommandMatch? {
        // Avoid colliding with "open settings" (system settings) unless handled as an app
        openSettingsRegex.find(normalizedInput)?.let { match ->
            val appQuery = match.groupValues[1].trim()
            if (appQuery.isNotBlank() && appQuery != "my" && appQuery != "phone") {
                return CommandMatch(
                    command = this,
                    params = mapOf("name" to appQuery, "open_settings" to "true"),
                    confidence = 0.94f,
                    summary = "Open settings for '$appQuery'"
                )
            }
        }

        openAppRegex.find(normalizedInput)?.let { match ->
            val target = match.groupValues[1].trim()
            if (target.isBlank()) return null
            // Let dedicated commands handle flashlight/alarms/spotify-play
            if (target in setOf("flashlight", "torch", "alarms", "my alarms")) return null
            return CommandMatch(
                command = this,
                params = mapOf("name" to target, "open_settings" to "false"),
                confidence = 0.88f,
                summary = "Open app '$target'"
            )
        }
        return null
    }

    private data class InstalledApp(
        val label: String,
        val packageName: String
    )

    private fun queryInstalledApps(): List<InstalledApp> {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolved = pm.queryIntentActivities(mainIntent, PackageManager.MATCH_ALL)
        return resolved.mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            val label = info.loadLabel(pm).toString().trim()
            if (label.isEmpty()) null else InstalledApp(label, pkg)
        }.distinctBy { it.packageName }
    }

    override suspend fun execute(params: Map<String, String>, userName: String): CommandResult {
        val rawQuery = params["name"]?.trim().orEmpty()
        val openSettings = params["open_settings"] == "true"
        if (rawQuery.isBlank()) {
            return CommandResult.Error("Which app would you like me to open, $userName?", id)
        }

        val normalizedQuery = rawQuery.lowercase()
        val mappedQuery = appNicknames[normalizedQuery] ?: normalizedQuery
        val installedApps = queryInstalledApps()

        if (installedApps.isEmpty()) {
            return CommandResult.Error("I couldn't inspect installed apps on this device.", id)
        }

        // Exact match first (against label or package tail)
        val exact = installedApps.firstOrNull { app ->
            app.label.equals(mappedQuery, ignoreCase = true) ||
                app.label.equals(normalizedQuery, ignoreCase = true) ||
                app.packageName.substringAfterLast(".").equals(mappedQuery.replace(" ", ""), ignoreCase = true)
        }
        if (exact != null) {
            return launchOrOpenSettings(exact, openSettings, userName)
        }

        // Fuzzy match against all installed apps
        val best = FuzzyMatcher.findBestMatch(mappedQuery, installedApps) { it.label }
        if (best != null) {
            val (app, score) = best
            return when {
                score >= 0.76f -> launchOrOpenSettings(app, openSettings, userName)
                score >= 0.46f -> CommandResult.NeedsConfirmation(
                    spokenPrompt = "I couldn't find $rawQuery — did you mean ${app.label}?",
                    title = "Did you mean ${app.label}?",
                    detail = if (openSettings) "Open Android settings for ${app.label}" else "Launch ${app.label}",
                    confirmLabel = "Open ${app.label}",
                    commandId = id,
                    onConfirm = { launchOrOpenSettings(app, openSettings, userName) }
                )
                else -> CommandResult.Error("I couldn't find an app named $rawQuery on your phone, $userName.", id)
            }
        }

        return CommandResult.Error("I couldn't find $rawQuery installed on your phone, $userName.", id)
    }

    private fun launchOrOpenSettings(
        app: InstalledApp,
        openSettings: Boolean,
        userName: String
    ): CommandResult {
        return try {
            if (openSettings) {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", app.packageName, null)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                CommandResult.Success(
                    spokenResponse = "Opening ${app.label} settings, $userName.",
                    commandId = id
                )
            } else {
                val launchIntent = context.packageManager.getLaunchIntentForPackage(app.packageName)
                if (launchIntent != null) {
                    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(launchIntent)
                    CommandResult.Success(
                        spokenResponse = "Opening ${app.label}, $userName.",
                        commandId = id
                    )
                } else {
                    CommandResult.Error("${app.label} doesn't have a launchable screen.", id)
                }
            }
        } catch (e: Exception) {
            CommandResult.Error("Couldn't open ${app.label}: ${e.localizedMessage ?: "system error"}", id)
        }
    }
}
