// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [MemoryEntity::class, MessageEntity::class, MemoryFts::class, MessageFts::class],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): InayaDao

    companion object {
        /** Adds the pinned flag to saved memories without deleting existing data. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE memories ADD COLUMN pinned INTEGER NOT NULL DEFAULT 0")
            }
        }
    }
}
