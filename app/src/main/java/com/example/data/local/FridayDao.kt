package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface FridayDao {

    @Query("SELECT * FROM chat_messages ORDER BY timestampMs ASC")
    fun observeAllMessages(): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages ORDER BY timestampMs DESC LIMIT :limit")
    fun observeRecentMessages(limit: Int = 50): Flow<List<ChatMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ChatMessageEntity): Long

    @Query("DELETE FROM chat_messages WHERE id = :id")
    suspend fun deleteMessage(id: Long)

    @Query("DELETE FROM chat_messages")
    suspend fun clearAllMessages()

    @Query("SELECT * FROM contact_nicknames ORDER BY nickname ASC")
    fun observeAllNicknames(): Flow<List<ContactNicknameEntity>>

    @Query("SELECT * FROM contact_nicknames")
    suspend fun getAllNicknames(): List<ContactNicknameEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNickname(nickname: ContactNicknameEntity): Long

    @Query("DELETE FROM contact_nicknames WHERE id = :id")
    suspend fun deleteNickname(id: Long)

    // Phase 2: Encrypted Personal Memories
    @Query("SELECT * FROM personal_memories ORDER BY createdAtMs DESC")
    fun observeAllMemories(): Flow<List<PersonalMemoryEntity>>

    @Query("SELECT * FROM personal_memories ORDER BY createdAtMs DESC")
    suspend fun getAllMemories(): List<PersonalMemoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMemory(memory: PersonalMemoryEntity): Long

    @Query("DELETE FROM personal_memories WHERE id = :id")
    suspend fun deleteMemory(id: Long)

    @Query("DELETE FROM personal_memories")
    suspend fun clearAllMemories()

    // Phase 2: Reminders
    @Query("SELECT * FROM reminders ORDER BY isCompleted ASC, triggerAtMs ASC")
    fun observeAllReminders(): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders WHERE isCompleted = 0 ORDER BY triggerAtMs ASC")
    suspend fun getPendingReminders(): List<ReminderEntity>

    @Query("SELECT * FROM reminders WHERE triggerAtMs >= :startMs AND triggerAtMs < :endMs AND isCompleted = 0 ORDER BY triggerAtMs ASC")
    suspend fun getRemindersBetween(startMs: Long, endMs: Long): List<ReminderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReminder(reminder: ReminderEntity): Long

    @Query("UPDATE reminders SET isCompleted = :completed WHERE id = :id")
    suspend fun setReminderCompleted(id: Long, completed: Boolean)

    @Query("DELETE FROM reminders WHERE id = :id")
    suspend fun deleteReminder(id: Long)

    // Phase 4: Routines
    @Query("SELECT * FROM routines ORDER BY createdAtMs ASC")
    fun observeAllRoutines(): Flow<List<RoutineEntity>>

    @Query("SELECT * FROM routines")
    suspend fun getAllRoutines(): List<RoutineEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRoutine(routine: RoutineEntity): Long

    @Query("UPDATE routines SET enabled = :enabled WHERE id = :id")
    suspend fun setRoutineEnabled(id: Long, enabled: Boolean)

    @Query("DELETE FROM routines WHERE id = :id")
    suspend fun deleteRoutine(id: Long)

    // Phase 4: Custom Voice Shortcuts
    @Query("SELECT * FROM voice_shortcuts ORDER BY spokenPhrase ASC")
    fun observeAllShortcuts(): Flow<List<VoiceShortcutEntity>>

    @Query("SELECT * FROM voice_shortcuts")
    suspend fun getAllShortcuts(): List<VoiceShortcutEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertShortcut(shortcut: VoiceShortcutEntity): Long

    @Query("DELETE FROM voice_shortcuts WHERE id = :id")
    suspend fun deleteShortcut(id: Long)
}
