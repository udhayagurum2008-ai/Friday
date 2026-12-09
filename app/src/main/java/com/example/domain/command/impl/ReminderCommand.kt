package com.example.domain.command.impl

import com.example.data.repository.FridayReminderRepository
import com.example.domain.command.CommandCategory
import com.example.domain.command.CommandMatch
import com.example.domain.command.CommandResult
import com.example.domain.command.FridayCommand
import com.example.domain.command.ToolDescriptor
import com.example.domain.command.ToolParameterSpec
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ReminderCommand @Inject constructor(
    private val reminderRepository: FridayReminderRepository
) : FridayCommand {

    override val id: String = "create_reminder"
    override val displayName: String = "Voice Reminders"
    override val category: CommandCategory = CommandCategory.PRODUCTIVITY
    override val priority: Int = 92

    override val keywords: List<String> = listOf(
        "remind me", "reminder", "my reminders", "list reminders"
    )

    override val examplePhrases: List<String> = listOf(
        "Remind me to drink water in 30 minutes",
        "Remind me to call the dentist tomorrow at 10 am",
        "Show my reminders"
    )

    override val toolDescriptor: ToolDescriptor = ToolDescriptor(
        name = "create_reminder",
        description = "Create a scheduled reminder notification for the user or list upcoming reminders.",
        parameters = listOf(
            ToolParameterSpec("text", "string", "What to remind the user about"),
            ToolParameterSpec("time", "string", "Natural time such as 'in 20 minutes', 'at 6 pm', 'tomorrow at 9 am', or ISO-8601 timestamp")
        )
    )

    private val listRegex = Regex("^(?:show|list|read|what are)\\s+(?:my\\s+)?reminders?$")
    private val remindInRegex = Regex("^remind\\s+me\\s+(?:to\\s+)?(.+?)\\s+(in\\s+\\d+\\s*(?:hours?|hrs?|minutes?|mins?|seconds?|secs?).*)$")
    private val remindAtRegex = Regex("^remind\\s+me\\s+(?:to\\s+)?(.+?)\\s+((?:tomorrow\\s+)?at\\s+\\d{1,2}(?::\\d{2})?\\s*(?:a\\.?m\\.?|p\\.?m\\.?)?)$")
    private val timeFirstRegex = Regex("^remind\\s+me\\s+((?:in\\s+\\d+\\s*(?:hours?|hrs?|minutes?|mins?))|(?:(?:tomorrow\\s+)?at\\s+\\d{1,2}(?::\\d{2})?\\s*(?:a\\.?m\\.?|p\\.?m\\.?)?))\\s+(?:to\\s+)?(.+)$")

    override fun parse(normalizedInput: String, rawInput: String): CommandMatch? {
        if (listRegex.matches(normalizedInput)) {
            return CommandMatch(this, mapOf("action" to "list"), 0.94f, "List reminders")
        }
        remindInRegex.find(normalizedInput)?.let { m ->
            return CommandMatch(
                this,
                mapOf("action" to "create", "text" to m.groupValues[1].trim(), "time" to m.groupValues[2].trim()),
                0.95f,
                "Remind '${m.groupValues[1].trim()}'"
            )
        }
        remindAtRegex.find(normalizedInput)?.let { m ->
            return CommandMatch(
                this,
                mapOf("action" to "create", "text" to m.groupValues[1].trim(), "time" to m.groupValues[2].trim()),
                0.95f,
                "Remind '${m.groupValues[1].trim()}'"
            )
        }
        timeFirstRegex.find(normalizedInput)?.let { m ->
            return CommandMatch(
                this,
                mapOf("action" to "create", "time" to m.groupValues[1].trim(), "text" to m.groupValues[2].trim()),
                0.94f,
                "Remind '${m.groupValues[2].trim()}'"
            )
        }
        return null
    }

    override suspend fun execute(params: Map<String, String>, userName: String): CommandResult {
        if (params["action"] == "list") {
            val pending = reminderRepository.getPendingReminders()
            if (pending.isEmpty()) {
                return CommandResult.Success("You have no active reminders right now, $userName.", commandId = id)
            }
            val fmt = SimpleDateFormat("MMM d, h:mm a", Locale.US)
            val lines = pending.take(4).joinToString(". ") { "${it.text} at ${fmt.format(Date(it.triggerAtMs))}" }
            return CommandResult.Success("You have ${pending.size} reminders: $lines.", commandId = id)
        }

        val text = params["text"]?.trim().orEmpty()
        val timeSpec = params["time"]?.trim().orEmpty()
        if (text.isBlank()) {
            return CommandResult.Error("What should I remind you about, $userName?", id)
        }

        val triggerMs = parseNaturalTimeToEpochMs(timeSpec)
        reminderRepository.createReminder(text, triggerMs)
        val pretty = SimpleDateFormat("EEE, h:mm a", Locale.US).format(Date(triggerMs))
        return CommandResult.Success(
            spokenResponse = "Reminder set for $pretty: $text, $userName.",
            commandId = id
        )
    }

    companion object {
        fun parseNaturalTimeToEpochMs(spec: String): Long {
            val lower = spec.lowercase().trim()
            val nowMs = System.currentTimeMillis()

            // ISO-8601 attempt (e.g. from Gemini tool call)
            runCatching {
                val ldt = LocalDateTime.parse(spec.trim().substringBefore("Z").substringBefore("+"))
                return ldt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            }

            // Relative duration: "in 20 minutes", "in 1 hour 15 mins"
            val relRegex = Regex("(\\d+)\\s*(hours?|hrs?|h|minutes?|mins?|m|seconds?|secs?|s)\\b")
            if (lower.startsWith("in ") || (relRegex.containsMatchIn(lower) && !lower.contains("at ") && !lower.contains(":"))) {
                var deltaMs = 0L
                for (m in relRegex.findAll(lower)) {
                    val v = m.groupValues[1].toLongOrNull() ?: continue
                    val u = m.groupValues[2]
                    deltaMs += when {
                        u.startsWith("h") -> v * 3_600_000L
                        u.startsWith("m") -> v * 60_000L
                        else -> v * 1_000L
                    }
                }
                if (deltaMs > 0L) return nowMs + deltaMs
            }

            // Clock time: "(tomorrow) at 6:30 pm"
            val clockMatch = Regex("(\\d{1,2})(?::(\\d{2}))?\\s*(a\\.?m\\.?|p\\.?m\\.?)?").find(lower)
            if (clockMatch != null) {
                var hour = clockMatch.groupValues[1].toInt().coerceIn(0, 23)
                val minute = clockMatch.groupValues[2].toIntOrNull()?.coerceIn(0, 59) ?: 0
                val meridiem = clockMatch.groupValues[3].replace(".", "")
                if (meridiem == "pm" && hour in 1..11) hour += 12
                if (meridiem == "am" && hour == 12) hour = 0

                var targetDate = LocalDate.now()
                if (lower.contains("tomorrow")) targetDate = targetDate.plusDays(1)
                var candidate = LocalDateTime.of(targetDate, LocalTime.of(hour, minute))
                if (!lower.contains("tomorrow") && candidate.isBefore(LocalDateTime.now())) {
                    candidate = candidate.plusDays(1)
                }
                return candidate.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            }

            // Default fallback: 15 minutes from now
            return nowMs + 15 * 60_000L
        }
    }
}
