package com.example.domain.command.impl

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.core.device.LocationHelper
import com.example.domain.command.CommandCategory
import com.example.domain.command.CommandMatch
import com.example.domain.command.CommandResult
import com.example.domain.command.FridayCommand
import com.example.domain.command.ToolDescriptor
import com.example.domain.command.ToolParameterSpec
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NavigationCommand @Inject constructor(
    @ApplicationContext private val context: Context,
    private val locationHelper: LocationHelper
) : FridayCommand {

    override val id: String = "navigation"
    override val displayName: String = "Google Maps & Nearby"
    override val category: CommandCategory = CommandCategory.NAVIGATION
    override val priority: Int = 91

    override val keywords: List<String> = listOf(
        "navigate", "directions", "take me to", "nearby", "near me", "where am i"
    )

    override val examplePhrases: List<String> = listOf(
        "Navigate to Chennai Airport",
        "Find coffee shops near me",
        "Where am I?"
    )

    override val toolDescriptor: ToolDescriptor = ToolDescriptor(
        name = "navigation",
        description = "Launch Google Maps turn-by-turn directions, search for nearby places, or report the user's current address.",
        parameters = listOf(
            ToolParameterSpec("action", "string", "navigate, search_nearby, or where_am_i"),
            ToolParameterSpec("query", "string", "Destination address or nearby place query", required = false),
            ToolParameterSpec("mode", "string", "driving, walking, transit, or bicycling", required = false)
        )
    )

    private val navRegex = Regex("^(?:navigate|directions|route|take me|drive|walk)\\s+(?:to\\s+)?(.+)$")
    private val nearbyRegex = Regex("^(?:find|search|show|look for)\\s+(.+?)\\s+(?:near me|nearby|around here)$")

    override fun parse(normalizedInput: String, rawInput: String): CommandMatch? {
        if (normalizedInput.contains("where am i") || normalizedInput.contains("my current location")) {
            return CommandMatch(this, mapOf("action" to "where_am_i"), 0.95f, "Check current location")
        }

        nearbyRegex.find(normalizedInput)?.let { m ->
            val place = m.groupValues[1].trim()
            return CommandMatch(
                this,
                mapOf("action" to "search_nearby", "query" to place),
                0.94f,
                "Search nearby '$place'"
            )
        }

        navRegex.find(normalizedInput)?.let { m ->
            val dest = m.groupValues[1].trim()
            val mode = when {
                normalizedInput.startsWith("walk") -> "walking"
                normalizedInput.contains("by train") || normalizedInput.contains("by bus") || normalizedInput.contains("transit") -> "transit"
                normalizedInput.contains("by bike") || normalizedInput.contains("cycling") -> "bicycling"
                else -> "driving"
            }
            if (dest.isNotBlank()) {
                return CommandMatch(
                    this,
                    mapOf("action" to "navigate", "query" to dest, "mode" to mode),
                    0.93f,
                    "Navigate to '$dest'"
                )
            }
        }
        return null
    }

    override suspend fun execute(params: Map<String, String>, userName: String): CommandResult {
        return when (params["action"]) {
            "where_am_i" -> handleWhereAmI(userName)
            "search_nearby" -> handleNearby(params["query"].orEmpty(), userName)
            else -> handleNavigate(params["query"].orEmpty(), params["mode"].orEmpty().ifBlank { "driving" }, userName)
        }
    }

    private suspend fun handleWhereAmI(userName: String): CommandResult {
        if (!locationHelper.hasLocationPermission()) {
            return CommandResult.Error("I need Location access to tell where you are, $userName. Tap Fix in Self-Check.", id)
        }
        val loc = locationHelper.getCurrentLocation()
            ?: return CommandResult.Error("Couldn't lock onto your GPS location right now, $userName.", id)
        val addr = locationHelper.reverseGeocode(loc.latitude, loc.longitude)
        val msg = if (!addr.isNullOrBlank()) {
            "You're currently near $addr, $userName."
        } else {
            String.format(Locale.US, "Your coordinates are %.4f, %.4f, %s.", loc.latitude, loc.longitude, userName)
        }
        return CommandResult.Success(msg, commandId = id)
    }

    private fun handleNearby(query: String, userName: String): CommandResult {
        if (query.isBlank()) return CommandResult.Error("What nearby place should I look for, $userName?", id)
        val uri = Uri.parse("geo:0,0?q=${Uri.encode(query)}")
        return launchMaps(uri, "Showing $query nearby on Google Maps, $userName.")
    }

    private fun handleNavigate(destination: String, mode: String, userName: String): CommandResult {
        if (destination.isBlank()) return CommandResult.Error("Where would you like to navigate to, $userName?", id)
        val modeCode = when (mode.lowercase()) {
            "walking", "walk" -> "w"
            "bicycling", "bike" -> "b"
            "two_wheeler" -> "l"
            else -> "d"
        }
        val uri = if (mode.equals("transit", ignoreCase = true)) {
            Uri.parse("https://www.google.com/maps/dir/?api=1&destination=${Uri.encode(destination)}&travelmode=transit")
        } else {
            Uri.parse("google.navigation:q=${Uri.encode(destination)}&mode=$modeCode")
        }
        return launchMaps(uri, "Starting $mode navigation to $destination, $userName.")
    }

    private fun launchMaps(uri: Uri, successMessage: String): CommandResult {
        val mapsPkg = "com.google.android.apps.maps"
        val hasMaps = runCatching { context.packageManager.getPackageInfo(mapsPkg, 0) }.isSuccess
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            if (hasMaps) setPackage(mapsPkg)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            CommandResult.Success(successMessage, commandId = id)
        } catch (_: Exception) {
            val webIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://www.google.com/maps/search/?api=1&query=${Uri.encode(uri.toString())}")
            ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            runCatching { context.startActivity(webIntent) }
            CommandResult.Success(successMessage, commandId = id)
        }
    }
}
