package com.example.data.repository

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.data.local.FridayDao
import com.example.data.local.ReminderEntity
import com.example.service.ReminderAlarmReceiver
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FridayReminderRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: FridayDao
) {
    val allReminders: Flow<List<ReminderEntity>> = dao.observeAllReminders()

    suspend fun getPendingReminders(): List<ReminderEntity> = dao.getPendingReminders()

    suspend fun getRemindersBetween(startMs: Long, endMs: Long): List<ReminderEntity> =
        dao.getRemindersBetween(startMs, endMs)

    suspend fun createReminder(text: String, triggerAtMs: Long): ReminderEntity {
        val id = dao.insertReminder(
            ReminderEntity(
                text = text.trim(),
                triggerAtMs = triggerAtMs
            )
        )
        val created = ReminderEntity(id = id, text = text.trim(), triggerAtMs = triggerAtMs)
        scheduleAlarm(created)
        return created
    }

    suspend fun markCompleted(id: Long, completed: Boolean) {
        dao.setReminderCompleted(id, completed)
        if (completed) cancelAlarm(id)
    }

    suspend fun deleteReminder(id: Long) {
        cancelAlarm(id)
        dao.deleteReminder(id)
    }

    private fun scheduleAlarm(reminder: ReminderEntity) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = buildPendingIntent(reminder.id, reminder.text)
        runCatching {
            val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                alarmManager.canScheduleExactAlarms()
            } else true

            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    reminder.triggerAtMs,
                    pending
                )
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    reminder.triggerAtMs,
                    pending
                )
            }
        }
    }

    private fun cancelAlarm(id: Long) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = buildPendingIntent(id, "")
        runCatching { alarmManager.cancel(pending) }
    }

    private fun buildPendingIntent(id: Long, text: String): PendingIntent {
        val intent = Intent(context, ReminderAlarmReceiver::class.java).apply {
            putExtra(ReminderAlarmReceiver.EXTRA_REMINDER_ID, id)
            putExtra(ReminderAlarmReceiver.EXTRA_REMINDER_TEXT, text)
        }
        return PendingIntent.getBroadcast(
            context,
            (id % Int.MAX_VALUE).toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
