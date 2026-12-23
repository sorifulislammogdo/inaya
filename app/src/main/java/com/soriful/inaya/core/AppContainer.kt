// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya.core

import android.app.Application
import androidx.room.Room
import com.soriful.inaya.config.RemoteConfigManager
import com.soriful.inaya.data.ChatRepository
import com.soriful.inaya.data.MemoryRepository
import com.soriful.inaya.data.SettingsRepository
import com.soriful.inaya.data.db.AppDatabase
import com.soriful.inaya.llm.LlmEngine
import com.soriful.inaya.profiles.AppProfiles
import com.soriful.inaya.voice.TtsManager
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Manual dependency container shared by all ViewModels. */
class AppContainer(app: Application) {
    val settingsRepository: SettingsRepository by lazy {
        SettingsRepository(app).also { repo ->
            repo.quotaProvider = { remoteConfig.thresholds() }
        }
    }
    val appProfiles: AppProfiles by lazy { AppProfiles(app) }

    val database: AppDatabase by lazy {
        Room.databaseBuilder(app, AppDatabase::class.java, "inaya.db")
            .addMigrations(AppDatabase.MIGRATION_1_2)
            .build()
    }

    val memoryRepository: MemoryRepository by lazy { MemoryRepository(database.dao()) }
    val chatRepository: ChatRepository by lazy { ChatRepository(database.dao()) }

    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(50, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .callTimeout(80, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    val remoteConfig: RemoteConfigManager by lazy { RemoteConfigManager(app, client) }

    val llmEngine: LlmEngine by lazy { LlmEngine(settingsRepository, client, remoteConfig) }

    val ttsManager: TtsManager by lazy { TtsManager(app, settingsRepository, client) }
}
