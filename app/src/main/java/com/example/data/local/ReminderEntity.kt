package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "reminders")
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val text: String,
    val triggerAtMs: Long,
    val isCompleted: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis()
)
