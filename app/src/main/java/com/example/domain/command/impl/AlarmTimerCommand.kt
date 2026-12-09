package com.example.domain.command.impl

import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import com.example.data.local.FridayPreferencesRepository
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
class AlarmTimerCommand @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferencesRepository: FridayPreferencesRepository
) : FridayCommand {

    override val id: String = "alarm_timer"
    override val displayName: String = "Alarms & Timers"
    override val category: CommandCategory = CommandCategory.ALARMS_TIMERS
    override val priority: Int = 93

    override val keywords: List<String> = listOf(
        "alarm", "wake me", "timer", "countdown"
    )

    override val examplePhrases: List<String> = listOf(
        "Set an alarm for 7:30 am",
        "Wake me up at 6 am called Workout",
        "Set a timer for 5 minutes",
        "Timer 30 seconds for tea"
    )

    override val toolDescriptor: ToolDescriptor = ToolDescriptor(
        name = "set_alarm_or_timer",
        description = "Set an Android alarm at a specific clock time or start a countdown timer for a duration.",
        parameters = listOf(
            ToolParameterSpec("kind", "string", "alarm, timer, or show_alarms"),
            ToolParameterSpec("hour", "integer", "Alarm hour 0-23", required = false),
            ToolParameterSpec("minute", "integer", "Alarm minute 0-59", required = false),
            ToolParameterSpec("seconds", "integer", "Timer duration in seconds", required = false),
            ToolParameterSpec("label", "string", "Optional alarm or timer label", required = false)
        )
    )

    private val showAlarmsRegex = Regex("^(?:show|list|open|check)\\s+(?:my\\s+)?alarms?$")
    private val cancelTimerRegex = Regex("^(?:cancel|stop|clear)\\s+(?:my\\s+)?timer$")
    private val timeRegex = Regex("(\\d{1,2})(?::(\\d{2}))?\\s*(a\\.?m\\.?|p\\.?m\\.?|morning|evening|night|afternoon)?")
    private val durationPartRegex = Regex("(\\d+)\\s*(hours?|hrs?|h|minutes?|mins?|m|seconds?|secs?|s)\\b")
    private val labelRegex = Regex("(?:called|named|labeled|for\\s+)(.+)$")

    override fun parse(normalizedInput: String, rawInput: String): CommandMatch? {
        if (showAlarmsRegex.matches(normalizedInput)) {
            return CommandMatch(this, mapOf("kind" to "show_alarms"), 0.95f, "Show alarms")
        }
        if (cancelTimerRegex.matches(normalizedInput)) {
            return CommandMatch(this, mapOf("kind" to "cancel_timer"), 0.93f, "Cancel active timer")
        }

        // Timer parsing
        if (normalizedInput.contains("timer") || normalizedInput.contains("countdown")) {
            var totalSeconds = 0
            for (m in durationPartRegex.findAll(normalizedInput)) {
                val value = m.groupValues[1].toIntOrNull() ?: continue
                val unit = m.groupValues[2]
                totalSeconds += when {
                    unit.startsWith("h") -> value * 3600
                    unit.startsWith("m") -> value * 60
                    else -> value
                }
            }
            if (totalSeconds > 0) {
                val label = extractLabel(normalizedInput, isTimer = true)
                return CommandMatch(
                    command = this,
                    params = mapOf(
                        "kind" to "timer",
                        "seconds" to totalSeconds.toString(),
                        "label" to label
                    ),
                    confidence = 0.95f,
                    summary = "Set timer for ${formatDuration(totalSeconds)}"
                )
            }
        }

        // Alarm parsing
        if (normalizedInput.contains("alarm") || normalizedInput.contains("wake me")) {
            // Find the clock time match
            val candidates = timeRegex.findAll(normalizedInput).toList()
            val timeMatch = candidates.firstOrNull { m ->
                val hr = m.groupValues[1].toIntOrNull() ?: -1
                hr in 0..23
            } ?: return null

            var hour = timeMatch.groupValues[1].toInt()
            val minute = timeMatch.groupValues[2].toIntOrNull()?.coerceIn(0, 59) ?: 0
            val meridiem = timeMatch.groupValues[3].replace(".", "").lowercase()

            when {
                meridiem in setOf("pm", "evening", "night", "afternoon") && hour in 1..11 -> hour += 12
                meridiem in setOf("am", "morning") && hour == 12 -> hour = 0
            }
            hour = hour.coerceIn(0, 23)

            val label = extractLabel(normalizedInput, isTimer = false)
            return CommandMatch(
                command = this,
                params = mapOf(
                    "kind" to "alarm",
                    "hour" to hour.toString(),
                    "minute" to minute.toString(),
                    "label" to label
                ),
                confidence = 0.95f,
                summary = "Set alarm for ${formatClock(hour, minute)}"
            )
        }

        return null
    }

    private fun extractLabel(normalizedInput: String, isTimer: Boolean): String {
        val afterCalled = Regex("(?:called|named|labeled)\\s+(.+)$").find(normalizedInput)
        if (afterCalled != null) return afterCalled.groupValues[1].trim()

        if (isTimer) {
            val afterDuration = Regex("(?:hours?|hrs?|minutes?|mins?|seconds?|secs?)\\s+(?:for\\s+)?([a-z][a-z\\s]{1,24})$")
                .find(normalizedInput)
            if (afterDuration != null) {
                val candidate = afterDuration.groupValues[1].trim()
                if (candidate !in setOf("please", "now", "me")) return candidate
            }
        }
        return ""
    }

    override suspend fun execute(params: Map<String, String>, userName: String): CommandResult {
        return when (params["kind"]) {
            "show_alarms" -> showAlarms(userName)
            "cancel_timer" -> {
                preferencesRepository.clearActiveTimer()
                CommandResult.Success("Cleared Friday's timer display, $userName.", commandId = id)
            }
            "timer" -> {
                val seconds = params["seconds"]?.toIntOrNull() ?: 60
                val label = params["label"].orEmpty().ifBlank { "Friday Timer" }
                setTimer(seconds, label, userName)
            }
            "alarm" -> {
                val hour = params["hour"]?.toIntOrNull() ?: 7
                val minute = params["minute"]?.toIntOrNull() ?: 0
                val label = params["label"].orEmpty().ifBlank { "Friday Alarm" }
                setAlarm(hour, minute, label, userName)
            }
            else -> CommandResult.Error("Tell me a time for an alarm or duration for a timer, $userName.", id)
        }
    }

    private fun showAlarms(userName: String): CommandResult {
        val intent = Intent(AlarmClock.ACTION_SHOW_ALARMS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            CommandResult.Success("Opening your alarms, $userName.", commandId = id)
        } catch (_: Exception) {
            CommandResult.Error("Couldn't find a Clock app on this device.", id)
        }
    }

    private fun setAlarm(hour: Int, minute: Int, label: String, userName: String): CommandResult {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            val prettyTime = formatClock(hour, minute)
            val labelText = if (label != "Friday Alarm") " labeled $label" else ""
            CommandResult.Success("Alarm set for $prettyTime$labelText, $userName.", commandId = id)
        } catch (_: Exception) {
            CommandResult.Error("Couldn't set the alarm — no compatible Clock app found.", id)
        }
    }

    private suspend fun setTimer(seconds: Int, label: String, userName: String): CommandResult {
        val endMs = System.currentTimeMillis() + (seconds * 1000L)
        preferencesRepository.setActiveTimer(label, endMs)

        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val pretty = formatDuration(seconds)
        return try {
            context.startActivity(intent)
            CommandResult.Success("Started a $pretty timer, $userName.", commandId = id)
        } catch (_: Exception) {
            // Even on devices without a system timer activity, Friday's built-in countdown pill tracks it!
            CommandResult.Success("Started a $pretty countdown right here in Friday, $userName.", commandId = id)
        }
    }

    private fun formatClock(hour24: Int, minute: Int): String {
        val amPm = if (hour24 >= 12) "PM" else "AM"
        val hour12 = when {
            hour24 == 0 -> 12
            hour24 > 12 -> hour24 - 12
            else -> hour24
        }
        return if (minute == 0) {
            "$hour12 $amPm"
        } else {
            String.format(Locale.US, "%d:%02d %s", hour12, minute, amPm)
        }
    }

    private fun formatDuration(totalSeconds: Int): String {
        val h = totalSeconds / 3600
        val m = (totalSeconds % 3600) / 60
        val s = totalSeconds % 60
        val parts = mutableListOf<String>()
        if (h > 0) parts.add("$h ${if (h == 1) "hour" else "hours"}")
        if (m > 0) parts.add("$m ${if (m == 1) "minute" else "minutes"}")
        if (s > 0) parts.add("$s ${if (s == 1) "second" else "seconds"}")
        return parts.joinToString(" and ").ifEmpty { "$totalSeconds seconds" }
    }
}
