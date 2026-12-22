// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.PrimaryKey

/** A user fact, preference or conversation summary stored on-device. */
@Entity(tableName = "memories")
data class MemoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val content: String,
    val category: String,
    val createdAt: Long,
    val updatedAt: Long,
    val source: String = "auto",
    val pinned: Boolean = false
)

/** A chat message (role: user, assistant or error). */
@Entity(tableName = "messages")
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val role: String,
    val content: String,
    val emotion: String? = null,
    val provider: String? = null,
    val model: String? = null,
    val createdAt: Long = 0
)

/** Full-text index for local memory search. rowid == memories.id */
@Fts4
@Entity(tableName = "memories_fts")
data class MemoryFts(
    @PrimaryKey @ColumnInfo(name = "rowid") val rowId: Long,
    val content: String
)

/** Full-text index for chat history. rowid == messages.id */
@Fts4
@Entity(tableName = "messages_fts")
data class MessageFts(
    @PrimaryKey @ColumnInfo(name = "rowid") val rowId: Long,
    val content: String
)
