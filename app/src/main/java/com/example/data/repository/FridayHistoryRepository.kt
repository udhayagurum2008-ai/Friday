package com.example.data.repository

import com.example.data.local.ChatMessageEntity
import com.example.data.local.ContactNicknameEntity
import com.example.data.local.FridayDao
import com.example.data.local.MessageRole
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FridayHistoryRepository @Inject constructor(
    private val dao: FridayDao
) {
    val allMessages: Flow<List<ChatMessageEntity>> = dao.observeAllMessages()
    val recentMessages: Flow<List<ChatMessageEntity>> = dao.observeRecentMessages(40)
    val allNicknames: Flow<List<ContactNicknameEntity>> = dao.observeAllNicknames()

    suspend fun recordMessage(
        role: MessageRole,
        text: String,
        commandId: String? = null,
        source: String = "OFFLINE",
        parsedSummary: String? = null,
        isError: Boolean = false
    ): Long {
        return dao.insertMessage(
            ChatMessageEntity(
                role = role.name,
                text = text,
                commandId = commandId,
                source = source,
                parsedSummary = parsedSummary,
                isError = isError
            )
        )
    }

    suspend fun deleteMessage(id: Long) = dao.deleteMessage(id)

    suspend fun clearHistory() = dao.clearAllMessages()

    suspend fun getAllNicknames(): List<ContactNicknameEntity> = dao.getAllNicknames()

    suspend fun saveNickname(nickname: String, contactName: String, phoneNumber: String = "") {
        dao.upsertNickname(
            ContactNicknameEntity(
                nickname = nickname.trim().lowercase(),
                contactName = contactName.trim(),
                phoneNumber = phoneNumber.trim()
            )
        )
    }

    suspend fun deleteNickname(id: Long) = dao.deleteNickname(id)
}
