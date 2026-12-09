package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "contact_nicknames",
    indices = [Index(value = ["nickname"], unique = true)]
)
data class ContactNicknameEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val nickname: String,
    val contactName: String,
    val phoneNumber: String = "",
    val updatedAtMs: Long = System.currentTimeMillis()
)
