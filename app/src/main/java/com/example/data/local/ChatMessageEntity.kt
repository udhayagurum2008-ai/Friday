package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class MessageRole {
    USER,
    FRIDAY,
    SYSTEM
}

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val role: String,
    val text: String,
    val commandId: String? = null,
    val source: String = "OFFLINE",
    val parsedSummary: String? = null,
    val isError: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis()
)
