// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya.voice

import android.content.Context
import com.soriful.inaya.data.LlmProvider
import com.soriful.inaya.data.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/** Speech-to-text using Groq's Whisper endpoint, with key rotation and timeout handling. */
class GroqStt(
    private val context: Context,
    private val settings: SettingsRepository,
    private val client: OkHttpClient
) {
    private fun apiKeys(): List<String> {
        val keys = settings.enabledKeys(LlmProvider.GROQ).map { it.trim() }.filter { it.isNotEmpty() }
        if (keys.isNotEmpty()) return keys
        return listOf(settings.getSecret(SettingsRepository.KEY_GROQ).trim()).filter { it.isNotEmpty() }
    }

    fun isAvailable(): Boolean = apiKeys().isNotEmpty()

    /** Transcribes the file, rotating through enabled Groq keys on failure. Returns null on failure. */
    suspend fun transcribe(audioFile: File, languageHint: String? = null): String? {
        val keys = apiKeys()
        if (keys.isEmpty() || !audioFile.exists() || audioFile.length() <= 0L) return null
        val model = settings.groqSttModel()
        val http = client.newBuilder()
            .callTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
        return withContext(Dispatchers.IO) {
            for (key in keys) {
                if (!audioFile.exists() || audioFile.length() <= 0L) return@withContext null
                val text = transcribeWithKey(http, key, model, audioFile, languageHint)
                if (!text.isNullOrBlank()) return@withContext text
            }
            null
        }
    }

    private fun transcribeWithKey(
        http: OkHttpClient,
        key: String,
        model: String,
        audioFile: File,
        languageHint: String?
    ): String? {
        return try {
            val bodyBuilder = MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("model", model)
                .addFormDataPart("response_format", "json")
            if (!languageHint.isNullOrBlank()) {
                bodyBuilder.addFormDataPart("language", languageHint)
            }
            bodyBuilder.addFormDataPart(
                "file",
                audioFile.name,
                audioFile.asRequestBody("audio/mp4".toMediaType())
            )
            val request = Request.Builder()
                .url("https://api.groq.com/openai/v1/audio/transcriptions")
                .header("Authorization", "Bearer $key")
                .post(bodyBuilder.build())
                .build()
            http.newCall(request).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return null
                val text = runCatching { JSONObject(raw).optString("text") }.getOrNull().orEmpty().trim()
                if (text.isBlank() || text.equals("null", ignoreCase = true) || text.equals("undefined", ignoreCase = true)) null else text
            }
        } catch (t: Throwable) {
            null
        }
    }
}
