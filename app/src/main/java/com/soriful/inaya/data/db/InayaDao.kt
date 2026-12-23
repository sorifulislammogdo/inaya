// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface InayaDao {

    // ---------- Memories ----------
    @Query("SELECT * FROM memories ORDER BY pinned DESC, updatedAt DESC")
    fun observeMemories(): Flow<List<MemoryEntity>>

    @Query("SELECT COUNT(*) FROM memories")
    fun observeMemoryCount(): Flow<Int>

    @Query("SELECT * FROM memories ORDER BY pinned DESC, updatedAt DESC LIMIT :limit")
    suspend fun recentMemories(limit: Int): List<MemoryEntity>

    @Query("SELECT * FROM memories WHERE pinned = 1 ORDER BY updatedAt DESC LIMIT :limit")
    suspend fun pinnedMemories(limit: Int): List<MemoryEntity>

    @Query("SELECT * FROM memories WHERE category = :category ORDER BY updatedAt DESC LIMIT :limit")
    suspend fun memoriesByCategory(category: String, limit: Int): List<MemoryEntity>

    @Query("SELECT * FROM memories WHERE lower(trim(content)) = :normalized LIMIT 1")
    suspend fun findMemoryByNormalized(normalized: String): MemoryEntity?

    @Query("SELECT * FROM memories WHERE id = :id")
    suspend fun memoryById(id: Long): MemoryEntity?

    @Query("SELECT * FROM memories ORDER BY updatedAt DESC")
    suspend fun allMemoriesOnce(): List<MemoryEntity>

    @Query("SELECT * FROM messages ORDER BY id ASC")
    suspend fun allMessagesOnce(): List<MessageEntity>

    @Query(
        "SELECT m.* FROM memories m JOIN memories_fts f ON m.id = f.rowid " +
            "WHERE memories_fts MATCH :match ORDER BY m.pinned DESC, m.updatedAt DESC LIMIT :limit"
    )
    suspend fun searchMemoryFts(match: String, limit: Int): List<MemoryEntity>

    @Query(
        "SELECT m.* FROM memories m WHERE lower(m.content) LIKE :like OR lower(m.category) LIKE :like " +
            "ORDER BY m.pinned DESC, m.updatedAt DESC LIMIT :limit"
    )
    suspend fun searchMemoryLike(like: String, limit: Int): List<MemoryEntity>

    @Insert
    suspend fun insertMemory(memory: MemoryEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMemoryFts(fts: MemoryFts)

    @Update
    suspend fun updateMemory(memory: MemoryEntity)

    @Query("DELETE FROM memories WHERE id = :id")
    suspend fun deleteMemoryById(id: Long)

    @Query("DELETE FROM memories_fts WHERE rowid = :id")
    suspend fun deleteMemoryFts(id: Long)

    @Query("DELETE FROM memories")
    suspend fun clearMemories()

    @Query("DELETE FROM memories_fts")
    suspend fun clearMemoryFts()

    // ---------- Messages ----------
    @Query("SELECT * FROM messages ORDER BY id ASC")
    fun observeMessages(): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE role IN ('user', 'assistant') ORDER BY id DESC LIMIT :limit")
    suspend fun recentDialogue(limit: Int): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE role IN ('user', 'assistant') ORDER BY id DESC LIMIT :limit OFFSET :offset")
    suspend fun dialoguePage(limit: Int, offset: Int): List<MessageEntity>

    @Query("SELECT COUNT(*) FROM messages WHERE role IN ('user', 'assistant')")
    suspend fun dialogueCount(): Int

    @Query("SELECT COUNT(*) FROM messages")
    fun observeMessageCount(): Flow<Int>

    @Insert
    suspend fun insertMessage(message: MessageEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessageFts(fts: MessageFts)

    @Query(
        "SELECT m.* FROM messages m JOIN messages_fts f ON m.id = f.rowid " +
            "WHERE messages_fts MATCH :match ORDER BY m.id DESC LIMIT :limit"
    )
    suspend fun searchMessageFts(match: String, limit: Int): List<MessageEntity>

    @Query("DELETE FROM messages")
    suspend fun clearMessages()

    @Query("DELETE FROM messages_fts")
    suspend fun clearMessageFts()
}
