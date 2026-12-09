package com.example.domain.command.impl

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import com.example.domain.command.CommandCategory
import com.example.domain.command.CommandMatch
import com.example.domain.command.CommandResult
import com.example.domain.command.FridayCommand
import com.example.domain.command.ToolDescriptor
import com.example.domain.command.ToolParameterSpec
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

@Singleton
class DeviceStatusCommand @Inject constructor(
    @ApplicationContext private val context: Context
) : FridayCommand {

    override val id: String = "device_status"
    override val displayName: String = "Time, Math & Device Status"
    override val category: CommandCategory = CommandCategory.STATUS
    override val priority: Int = 85

    override val keywords: List<String> = listOf(
        "time", "date", "battery", "storage", "network", "wifi", "calculate", "what is"
    )

    override val examplePhrases: List<String> = listOf(
        "What time is it?",
        "Check battery level",
        "Storage status",
        "What is 24 times 7?"
    )

    override val toolDescriptor: ToolDescriptor = ToolDescriptor(
        name = "get_device_status",
        description = "Check current time, date, battery, storage, network status, or evaluate quick math offline.",
        parameters = listOf(
            ToolParameterSpec("metric", "string", "time, date, battery, storage, network, or math")
        )
    )

    private val mathRegex = Regex(
        "(?:what(?:'s| is)\\s+|calculate\\s+)?(-?\\d+(?:\\.\\d+)?)\\s*(plus|\\+|minus|-|times|multiplied by|x|\\*|divided by|over|/)\\s*(-?\\d+(?:\\.\\d+)?)"
    )

    override fun parse(normalizedInput: String, rawInput: String): CommandMatch? {
        return when {
            normalizedInput.contains("battery") || normalizedInput.contains("charge level") -> {
                CommandMatch(this, mapOf("metric" to "battery"), 0.94f, "Check battery level")
            }
            normalizedInput.contains("storage") || normalizedInput.contains("free space") || normalizedInput.contains("disk space") -> {
                CommandMatch(this, mapOf("metric" to "storage"), 0.94f, "Check storage space")
            }
            normalizedInput.contains("network") || normalizedInput.contains("internet status") || normalizedInput.contains("am i online") -> {
                CommandMatch(this, mapOf("metric" to "network"), 0.92f, "Check network status")
            }
            normalizedInput.contains("what time") || normalizedInput == "time" || normalizedInput == "current time" -> {
                CommandMatch(this, mapOf("metric" to "time"), 0.95f, "Tell current time")
            }
            normalizedInput.contains("what date") || normalizedInput.contains("today s date") ||
                normalizedInput.contains("what day is") || normalizedInput == "date" -> {
                CommandMatch(this, mapOf("metric" to "date"), 0.95f, "Tell today's date")
            }
            else -> {
                val m = mathRegex.find(normalizedInput) ?: return null
                CommandMatch(
                    command = this,
                    params = mapOf(
                        "metric" to "math",
                        "a" to m.groupValues[1],
                        "op" to m.groupValues[2],
                        "b" to m.groupValues[3]
                    ),
                    confidence = 0.91f,
                    summary = "Calculate ${m.groupValues[1]} ${m.groupValues[2]} ${m.groupValues[3]}"
                )
            }
        }
    }

    override suspend fun execute(params: Map<String, String>, userName: String): CommandResult {
        return when (params["metric"]) {
            "time" -> {
                val now = LocalTime.now().format(DateTimeFormatter.ofPattern("h:mm a", Locale.US))
                CommandResult.Success("It's $now, $userName.", commandId = id)
            }
            "date" -> {
                val today = LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.US))
                CommandResult.Success("Today is $today, $userName.", commandId = id)
            }
            "battery" -> {
                val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
                val pct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
                val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
                val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
                val suffix = if (charging) " and charging" else ""
                val msg = if (pct >= 0) "Battery is at $pct percent$suffix, $userName." else "Couldn't read battery level right now."
                CommandResult.Success(msg, commandId = id)
            }
            "storage" -> {
                val stat = StatFs(Environment.getDataDirectory().path)
                val availGb = stat.availableBytes / (1024.0 * 1024.0 * 1024.0)
                val totalGb = stat.totalBytes / (1024.0 * 1024.0 * 1024.0)
                val msg = String.format(
                    Locale.US,
                    "You have %.1f gigabytes free out of %.0f gigabytes, %s.",
                    availGb,
                    totalGb,
                    userName
                )
                CommandResult.Success(msg, commandId = id)
            }
            "network" -> {
                val cm = context.getSystemService(ConnectivityManager::class.java)
                val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
                val msg = when {
                    caps == null -> "You're currently offline, $userName — offline commands still work at full speed."
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Connected to Wi-Fi, $userName."
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Connected on mobile data, $userName."
                    else -> "Connected to the internet, $userName."
                }
                CommandResult.Success(msg, commandId = id)
            }
            "math" -> {
                val a = params["a"]?.toDoubleOrNull() ?: return CommandResult.Error("Couldn't parse the numbers.", id)
                val b = params["b"]?.toDoubleOrNull() ?: return CommandResult.Error("Couldn't parse the numbers.", id)
                val op = params["op"].orEmpty()
                val res = when (op) {
                    "plus", "+" -> a + b
                    "minus", "-" -> a - b
                    "times", "multiplied by", "x", "*" -> a * b
                    "divided by", "over", "/" -> {
                        if (b == 0.0) return CommandResult.Error("Dividing by zero? Even I draw the line there, $userName.", id)
                        a / b
                    }
                    else -> return CommandResult.Error("Unsupported operation.", id)
                }
                val formatted = if (res == res.roundToInt().toDouble()) {
                    res.roundToInt().toString()
                } else {
                    String.format(Locale.US, "%.2f", res)
                }
                CommandResult.Success("That comes out to $formatted, $userName.", commandId = id)
            }
            else -> CommandResult.Error("Unknown status query.", id)
        }
    }
}
