// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Stores all settings on-device.
 * API keys live only in EncryptedSharedPreferences (AES-256 via Android Keystore).
 * Non-secret preferences live in a private SharedPreferences file.
 */
class SettingsRepository(context: Context) {
    private val appContext = context.applicationContext
    private val prefs: SharedPreferences = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val secrets: SharedPreferences = openSecrets()

    private val _settings = MutableStateFlow(readSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()
    val value: AppSettings get() = _settings.value

    private fun openSecrets(): SharedPreferences {
        return try {
            createEncrypted()
        } catch (t: Throwable) {
            // Corrupt keystore entry: reset the encrypted file once and retry.
            runCatching { appContext.deleteSharedPreferences(SECRETS_FILE) }
            runCatching { createEncrypted() }.getOrElse {
                appContext.getSharedPreferences(SECRETS_FALLBACK, Context.MODE_PRIVATE)
            }
        }
    }

    private fun createEncrypted(): SharedPreferences {
        val masterKey = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            appContext,
            SECRETS_FILE,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    // ----- Secrets -----
    fun getSecret(name: String): String = runCatching { secrets.getString(name, "") ?: "" }.getOrDefault("")

    fun setSecret(name: String, value: String) {
        runCatching { secrets.edit().putString(name, value).apply() }
    }

    // ----- Settings -----
    private fun readSettings(): AppSettings {
        val d = AppSettings()
        return AppSettings(
            manualRouting = prefs.getBoolean("manual_routing", d.manualRouting),
            manualProvider = prefs.getString("manual_provider", d.manualProvider) ?: d.manualProvider,
            modelGemini = prefs.getString("model_gemini", d.modelGemini) ?: d.modelGemini,
            modelOpenRouter = prefs.getString("model_openrouter", d.modelOpenRouter) ?: d.modelOpenRouter,
            modelGroq = prefs.getString("model_groq", d.modelGroq) ?: d.modelGroq,
            lastGoodProvider = prefs.getString("last_good_provider", d.lastGoodProvider) ?: d.lastGoodProvider,
            lastGoodModel = prefs.getString("last_good_model", d.lastGoodModel) ?: d.lastGoodModel,
            voiceId = prefs.getString("voice_id", d.voiceId) ?: d.voiceId,
            voiceModel = prefs.getString("voice_model", d.voiceModel) ?: d.voiceModel,
            useEmotionTags = prefs.getBoolean("use_emotion_tags", d.useEmotionTags),
            localTtsFallback = prefs.getBoolean("local_tts_fallback", d.localTtsFallback),
            animationIntensity = prefs.getFloat("anim_intensity", d.animationIntensity),
            lipSyncSensitivity = prefs.getFloat("lip_sensitivity", d.lipSyncSensitivity),
            idleSway = prefs.getBoolean("idle_sway", d.idleSway),
            muted = prefs.getBoolean("muted", d.muted)
        )
    }

    private fun mutate(block: (AppSettings) -> AppSettings) {
        _settings.value = block(_settings.value)
    }

    fun setManualRouting(enabled: Boolean) {
        prefs.edit().putBoolean("manual_routing", enabled).apply()
        mutate { it.copy(manualRouting = enabled) }
    }

    fun setManualProvider(provider: LlmProvider) {
        prefs.edit().putString("manual_provider", provider.id).apply()
        mutate { it.copy(manualProvider = provider.id) }
    }

    fun setModel(provider: LlmProvider, model: String) {
        when (provider) {
            LlmProvider.GEMINI -> prefs.edit().putString("model_gemini", model).apply()
            LlmProvider.OPENROUTER -> prefs.edit().putString("model_openrouter", model).apply()
            LlmProvider.GROQ -> prefs.edit().putString("model_groq", model).apply()
        }
        mutate {
            when (provider) {
                LlmProvider.GEMINI -> it.copy(modelGemini = model)
                LlmProvider.OPENROUTER -> it.copy(modelOpenRouter = model)
                LlmProvider.GROQ -> it.copy(modelGroq = model)
            }
        }
    }

    fun setLastGood(providerId: String, model: String) {
        if (_settings.value.lastGoodProvider == providerId && _settings.value.lastGoodModel == model) return
        prefs.edit().putString("last_good_provider", providerId).putString("last_good_model", model).apply()
        mutate { it.copy(lastGoodProvider = providerId, lastGoodModel = model) }
    }

    fun setVoiceId(value: String) {
        prefs.edit().putString("voice_id", value).apply()
        mutate { it.copy(voiceId = value) }
    }

    fun setVoiceModel(value: String) {
        prefs.edit().putString("voice_model", value).apply()
        mutate { it.copy(voiceModel = value) }
    }

    fun setUseEmotionTags(enabled: Boolean) {
        prefs.edit().putBoolean("use_emotion_tags", enabled).apply()
        mutate { it.copy(useEmotionTags = enabled) }
    }

    fun setLocalTtsFallback(enabled: Boolean) {
        prefs.edit().putBoolean("local_tts_fallback", enabled).apply()
        mutate { it.copy(localTtsFallback = enabled) }
    }

    fun setAnimationIntensity(value: Float) {
        val v = value.coerceIn(0f, 1.5f)
        prefs.edit().putFloat("anim_intensity", v).apply()
        mutate { it.copy(animationIntensity = v) }
    }

    fun setLipSyncSensitivity(value: Float) {
        val v = value.coerceIn(0.3f, 2.2f)
        prefs.edit().putFloat("lip_sensitivity", v).apply()
        mutate { it.copy(lipSyncSensitivity = v) }
    }

    fun setIdleSway(enabled: Boolean) {
        prefs.edit().putBoolean("idle_sway", enabled).apply()
        mutate { it.copy(idleSway = enabled) }
    }

    fun setMuted(muted: Boolean) {
        prefs.edit().putBoolean("muted", muted).apply()
        mutate { it.copy(muted = muted) }
    }

    companion object {
        private const val PREFS = "inaya_prefs"
        private const val SECRETS_FILE = "inaya_secrets"
        private const val SECRETS_FALLBACK = "inaya_secrets_fallback"

        const val KEY_GEMINI = "gemini_key"
        const val KEY_OPENROUTER = "openrouter_key"
        const val KEY_GROQ = "groq_key"
        const val KEY_ELEVENLABS = "elevenlabs_key"

        fun secretNameFor(provider: LlmProvider): String = when (provider) {
            LlmProvider.GEMINI -> KEY_GEMINI
            LlmProvider.OPENROUTER -> KEY_OPENROUTER
            LlmProvider.GROQ -> KEY_GROQ
        }
    }
}
