// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya.data

import com.soriful.inaya.data.db.InayaDao
import com.soriful.inaya.data.db.MessageEntity
import com.soriful.inaya.data.db.MessageFts
import kotlinx.coroutines.flow.Flow

class ChatRepository(private val dao: InayaDao) {

    val messages: Flow<List<MessageEntity>> = dao.observeMessages()
    val messageCount: Flow<Int> = dao.observeMessageCount()

    suspend fun addMessage(
        role: String,
        content: String,
        emotion: String? = null,
        provider: String? = null,
        model: String? = null,
        createdAt: Long = System.currentTimeMillis()
    ): Long {
        val id = dao.insertMessage(
            MessageEntity(
                role = role,
                content = content,
                emotion = emotion,
                provider = provider,
                model = model,
                createdAt = createdAt
            )
        )
        dao.upsertMessageFts(MessageFts(id, content.take(4000)))
        return id
    }

    /** Most recent dialogue lines, oldest first, for LLM context. */
    suspend fun recentDialogue(limit: Int): List<ChatMessage> =
        dao.recentDialogue(limit).filter { it.role == "user" || it.role == "assistant" }
            .reversed().map { ChatMessage(it.role, it.content) }

    suspend fun dialogueCount(): Int = dao.dialogueCount()

    suspend fun clearHistory() {
        dao.clearMessages()
        dao.clearMessageFts()
    }
}
