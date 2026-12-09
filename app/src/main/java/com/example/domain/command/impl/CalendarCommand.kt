package com.example.domain.command.impl

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.example.data.repository.FridayReminderRepository
import com.example.domain.command.CommandCategory
import com.example.domain.command.CommandMatch
import com.example.domain.command.CommandResult
import com.example.domain.command.FridayCommand
import com.example.domain.command.ToolDescriptor
import com.example.domain.command.ToolParameterSpec
import dagger.hilt.android.qualifiers.ApplicationContext
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CalendarCommand @Inject constructor(
    @ApplicationContext private val context: Context,
    private val reminderRepository: FridayReminderRepository
) : FridayCommand {

    override val id: String = "calendar"
    override val displayName: String = "Calendar & Schedule"
    override val category: CommandCategory = CommandCategory.PRODUCTIVITY
    override val priority: Int = 91

    override val keywords: List<String> = listOf(
        "what s my day", "my schedule", "calendar", "add event", "schedule a meeting"
    )

    override val examplePhrases: List<String> = listOf(
        "What's my day looking like?",
        "What's on my calendar tomorrow?",
        "Add calendar event Team Sync tomorrow at 11 am"
    )

    override val toolDescriptor: ToolDescriptor = ToolDescriptor(
        name = "calendar",
        description = "Read the user's schedule for a date or add a new event to Android Calendar.",
        parameters = listOf(
            ToolParameterSpec("action", "string", "get_schedule or add_event"),
            ToolParameterSpec("date", "string", "today, tomorrow, or YYYY-MM-DD", required = false),
            ToolParameterSpec("title", "string", "Event title when adding an event", required = false),
            ToolParameterSpec("start", "string", "Start time (natural language or ISO-8601)", required = false),
            ToolParameterSpec("end", "string", "Optional end time", required = false)
        )
    )

    private val scheduleRegex = Regex(
        "^(?:what(?:'s|\\s+s|\\s+is)\\s+(?:my\\s+day|on\\s+my\\s+calendar|my\\s+schedule|planned)|check\\s+(?:my\\s+)?(?:calendar|schedule))(.*)$"
    )
    private val addEventRegex = Regex(
        "^(?:add\\s+(?:a\\s+)?(?:calendar\\s+)?event|schedule(?:\\s+a)?)\\s+(.+?)\\s+((?:tomorrow\\s+)?at\\s+\\d{1,2}(?::\\d{2})?\\s*(?:a\\.?m\\.?|p\\.?m\\.?)?|in\\s+\\d+\\s*(?:hours?|minutes?))$"
    )

    override fun parse(normalizedInput: String, rawInput: String): CommandMatch? {
        addEventRegex.find(normalizedInput)?.let { m ->
            return CommandMatch(
                command = this,
                params = mapOf(
                    "action" to "add_event",
                    "title" to m.groupValues[1].trim(),
                    "start" to m.groupValues[2].trim()
                ),
                confidence = 0.94f,
                summary = "Add event '${m.groupValues[1].trim()}'"
            )
        }

        if (scheduleRegex.containsMatchIn(normalizedInput) || normalizedInput == "my day" || normalizedInput == "my schedule") {
            val date = if (normalizedInput.contains("tomorrow")) "tomorrow" else "today"
            return CommandMatch(
                command = this,
                params = mapOf("action" to "get_schedule", "date" to date),
                confidence = 0.94f,
                summary = "Get schedule ($date)"
            )
        }
        return null
    }

    override suspend fun execute(params: Map<String, String>, userName: String): CommandResult {
        return when (params["action"]) {
            "add_event" -> addCalendarEvent(
                title = params["title"].orEmpty(),
                startSpec = params["start"].orEmpty(),
                endSpec = params["end"].orEmpty(),
                userName = userName
            )
            else -> getSchedule(params["date"].orEmpty().ifBlank { "today" }, userName)
        }
    }

    private suspend fun getSchedule(dateSpec: String, userName: String): CommandResult {
        val zone = ZoneId.systemDefault()
        val targetDate = when (dateSpec.lowercase().trim()) {
            "tomorrow" -> LocalDate.now().plusDays(1)
            "today", "" -> LocalDate.now()
            else -> runCatching { LocalDate.parse(dateSpec.trim()) }.getOrDefault(LocalDate.now())
        }

        val startMs = targetDate.atStartOfDay(zone).toInstant().toEpochMilli()
        val endMs = targetDate.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val timeFmt = SimpleDateFormat("h:mm a", Locale.US)

        val entries = mutableListOf<Pair<Long, String>>()

        // Include Friday's own reminders due that day
        val reminders = reminderRepository.getRemindersBetween(startMs, endMs)
        reminders.forEach { r ->
            entries.add(r.triggerAtMs to "Reminder: ${r.text} at ${timeFmt.format(Date(r.triggerAtMs))}")
        }

        val hasReadCalendar = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CALENDAR
        ) == PackageManager.PERMISSION_GRANTED

        if (hasReadCalendar) {
            runCatching {
                val builder = CalendarContract.Instances.CONTENT_URI.buildUpon()
                ContentUris.appendId(builder, startMs)
                ContentUris.appendId(builder, endMs)

                context.contentResolver.query(
                    builder.build(),
                    arrayOf(
                        CalendarContract.Instances.TITLE,
                        CalendarContract.Instances.BEGIN,
                        CalendarContract.Instances.ALL_DAY
                    ),
                    null,
                    null,
                    "${CalendarContract.Instances.BEGIN} ASC"
                )?.use { cursor ->
                    val titleIdx = cursor.getColumnIndex(CalendarContract.Instances.TITLE)
                    val beginIdx = cursor.getColumnIndex(CalendarContract.Instances.BEGIN)
                    val allDayIdx = cursor.getColumnIndex(CalendarContract.Instances.ALL_DAY)
                    while (cursor.moveToNext()) {
                        val title = cursor.getString(titleIdx)?.trim().orEmpty()
                        val begin = cursor.getLong(beginIdx)
                        val allDay = cursor.getInt(allDayIdx) == 1
                        if (title.isNotEmpty()) {
                            val desc = if (allDay) "$title (all day)" else "$title at ${timeFmt.format(Date(begin))}"
                            entries.add(begin to desc)
                        }
                    }
                }
            }
        }

        val dayLabel = when (targetDate) {
            LocalDate.now() -> "today"
            LocalDate.now().plusDays(1) -> "tomorrow"
            else -> targetDate.toString()
        }

        if (entries.isEmpty()) {
            val hint = if (!hasReadCalendar) " (Grant Calendar permission in Self-Check to include Google Calendar events.)" else ""
            return CommandResult.Success("Your schedule for $dayLabel is completely clear, $userName.$hint", commandId = id)
        }

        val sorted = entries.sortedBy { it.first }.take(5).joinToString("; ") { it.second }
        return CommandResult.Success(
            spokenResponse = "For $dayLabel you have ${entries.size} item${if (entries.size == 1) "" else "s"}, $userName: $sorted.",
            commandId = id
        )
    }

    private fun addCalendarEvent(
        title: String,
        startSpec: String,
        endSpec: String,
        userName: String
    ): CommandResult {
        if (title.isBlank()) {
            return CommandResult.Error("What should I title the calendar event, $userName?", id)
        }
        val startMs = ReminderCommand.parseNaturalTimeToEpochMs(startSpec)
        val endMs = if (endSpec.isNotBlank()) {
            ReminderCommand.parseNaturalTimeToEpochMs(endSpec).coerceAtLeast(startMs + 1_800_000L)
        } else {
            startMs + 3_600_000L
        }
        val pretty = SimpleDateFormat("EEE, MMM d 'at' h:mm a", Locale.US).format(Date(startMs))

        val canWrite = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_CALENDAR
        ) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_CALENDAR
            ) == PackageManager.PERMISSION_GRANTED

        if (canWrite) {
            val calendarId = findPrimaryCalendarId()
            if (calendarId != null) {
                val values = ContentValues().apply {
                    put(CalendarContract.Events.DTSTART, startMs)
                    put(CalendarContract.Events.DTEND, endMs)
                    put(CalendarContract.Events.TITLE, title)
                    put(CalendarContract.Events.CALENDAR_ID, calendarId)
                    put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
                }
                val inserted = runCatching {
                    context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
                }.getOrNull()
                if (inserted != null) {
                    return CommandResult.Success("Added \"$title\" to your calendar for $pretty, $userName.", commandId = id)
                }
            }
        }

        // Fallback: open Calendar insert screen with event pre-filled
        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, title)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMs)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMs)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            CommandResult.Success("Opened Calendar to save \"$title\" for $pretty, $userName.", commandId = id)
        } catch (e: Exception) {
            CommandResult.Error("Couldn't open Calendar: ${e.localizedMessage}", id)
        }
    }

    private fun findPrimaryCalendarId(): Long? {
        return runCatching {
            context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.IS_PRIMARY),
                "${CalendarContract.Calendars.VISIBLE} = 1",
                null,
                "${CalendarContract.Calendars.IS_PRIMARY} DESC"
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getLong(0) else null
            }
        }.getOrNull()
    }
}
