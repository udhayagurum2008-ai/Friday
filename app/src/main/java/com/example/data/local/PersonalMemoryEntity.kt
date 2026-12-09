package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "personal_memories")
data class PersonalMemoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val encryptedFact: String,
    val category: String = "General",
    val createdAtMs: Long = System.currentTimeMillis()
)

data class PersonalMemory(
    val id: Long,
    val fact: String,
    val category: String,
    val createdAtMs: Long
)
