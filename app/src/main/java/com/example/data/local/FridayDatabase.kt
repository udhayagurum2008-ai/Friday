package com.example.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        ChatMessageEntity::class,
        ContactNicknameEntity::class,
        PersonalMemoryEntity::class,
        ReminderEntity::class,
        RoutineEntity::class,
        VoiceShortcutEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class FridayDatabase : RoomDatabase() {
    abstract fun fridayDao(): FridayDao
}
