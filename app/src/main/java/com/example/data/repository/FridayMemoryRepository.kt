package com.example.data.repository

import com.example.core.security.MemoryCrypto
import com.example.data.local.FridayDao
import com.example.data.local.PersonalMemory
import com.example.data.local.PersonalMemoryEntity
import com.example.domain.command.FuzzyMatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FridayMemoryRepository @Inject constructor(
    private val dao: FridayDao,
    private val crypto: MemoryCrypto
) {
    val allMemories: Flow<List<PersonalMemory>> = dao.observeAllMemories().map { entities ->
        entities.map { entity ->
            PersonalMemory(
                id = entity.id,
                fact = crypto.decrypt(entity.encryptedFact),
                category = entity.category,
                createdAtMs = entity.createdAtMs
            )
        }
    }

    suspend fun getAllMemories(): List<PersonalMemory> {
        return dao.getAllMemories().map { entity ->
            PersonalMemory(
                id = entity.id,
                fact = crypto.decrypt(entity.encryptedFact),
                category = entity.category,
                createdAtMs = entity.createdAtMs
            )
        }
    }

    suspend fun remember(fact: String, category: String = "General"): Long {
        val encrypted = crypto.encrypt(fact.trim())
        return dao.insertMemory(
            PersonalMemoryEntity(
                encryptedFact = encrypted,
                category = category
            )
        )
    }

    suspend fun recall(query: String): List<PersonalMemory> {
        val all = getAllMemories()
        val cleanedQuery = FuzzyMatcher.normalize(query)
        if (cleanedQuery.isBlank() || cleanedQuery == "everything" || cleanedQuery == "all") {
            return all
        }
        val queryTokens = cleanedQuery.split(" ").filter { it.length >= 2 }.toSet()
        return all.mapNotNull { mem ->
            val normFact = FuzzyMatcher.normalize(mem.fact)
            val factTokens = normFact.split(" ").filter { it.length >= 2 }.toSet()
            val overlap = if (queryTokens.isNotEmpty()) {
                queryTokens.intersect(factTokens).size.toFloat() / queryTokens.size.toFloat()
            } else 0f
            val containsBoost = if (normFact.contains(cleanedQuery)) 1.0f else 0f
            val sim = maxOf(overlap, containsBoost, FuzzyMatcher.similarity(cleanedQuery, normFact))
            if (sim >= 0.30f) mem to sim else null
        }.sortedByDescending { it.second }.map { it.first }
    }

    suspend fun deleteMemory(id: Long) = dao.deleteMemory(id)

    suspend fun clearAllMemories() = dao.clearAllMemories()
}
