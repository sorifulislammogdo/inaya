// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.soriful.inaya.config.QuotaThresholds
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/** Stores all settings on-device. API keys live only in EncryptedSharedPreferences. */
class SettingsRepository(context: Context) {
    private val appContext = context.applicationContext
    private val prefs: SharedPreferences = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val secrets: SharedPreferences = openSecrets()

    private val _settings = MutableStateFlow(readSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()
    val value: AppSettings get() = _settings.value

    /** Optional quota thresholds from remote config. Defaults apply when unset. */
    @Volatile
    var quotaProvider: () -> QuotaThresholds = { QuotaThresholds() }

    private fun openSecrets(): SharedPreferences {
        return try {
            createEncrypted()
        } catch (t: Throwable) {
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

    // ----- Secrets (legacy single-key) -----
    fun getSecret(name: String): String = runCatching { secrets.getString(name, "") ?: "" }.getOrDefault("")

    fun setSecret(name: String, value: String) {
        runCatching { secrets.edit().putString(name, value).apply() }
    }

    // ----- Multi-key pool per provider -----
    fun apiKeyPool(provider: LlmProvider): List<ProviderKey> {
        val raw = runCatching { secrets.getString(poolKey(provider), null) }.getOrNull()
        val list = ProviderKey.listFromJson(raw)
        if (list.isNotEmpty()) return list
        // Migrate legacy single key if present.
        val legacy = getSecret(secretNameFor(provider)).trim()
        return if (legacy.isNotEmpty()) listOf(ProviderKey(id = "legacy", value = legacy, enabled = true)) else emptyList()
    }

    fun setApiKeyPool(provider: LlmProvider, keys: List<ProviderKey>) {
        runCatching { secrets.edit().putString(poolKey(provider), ProviderKey.listToJson(keys)).apply() }
        // Keep legacy single-key in sync (first enabled) for older code paths.
        val first = keys.firstOrNull { it.enabled }?.value.orEmpty()
        setSecret(secretNameFor(provider), first)
    }

    fun enabledKeys(provider: LlmProvider): List<String> = apiKeyPool(provider).filter { it.enabled }.map { it.value }

    // ----- ElevenLabs key pool (TTS provider) -----
    fun elevenLabsKeyPool(): List<ProviderKey> {
        val raw = runCatching { secrets.getString("pool_elevenlabs", null) }.getOrNull()
        val list = ProviderKey.listFromJson(raw)
        if (list.isNotEmpty()) return list
        val legacy = getSecret(KEY_ELEVENLABS).trim()
        return if (legacy.isNotEmpty()) listOf(ProviderKey(id = "legacy", value = legacy, enabled = true)) else emptyList()
    }

    fun setElevenLabsKeyPool(keys: List<ProviderKey>) {
        runCatching { secrets.edit().putString("pool_elevenlabs", ProviderKey.listToJson(keys)).apply() }
        val first = keys.firstOrNull { it.enabled }?.value.orEmpty()
        setSecret(KEY_ELEVENLABS, first)
    }

    fun enabledElevenLabsKeys(): List<String> = elevenLabsKeyPool().filter { it.enabled }.map { it.value }

    // ----- Multi-model list per provider -----
    fun modelList(provider: LlmProvider): List<String> {
        val raw = prefs.getString(modelListKey(provider), null)
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { arr.optString(it).trim().takeIf { s -> s.isNotBlank() } }
        }.getOrDefault(emptyList())
    }

    fun setModelList(provider: LlmProvider, models: List<String>) {
        val arr = JSONArray()
        models.map { it.trim() }.filter { it.isNotBlank() }.distinct().forEach { arr.put(it) }
        prefs.edit().putString(modelListKey(provider), arr.toString()).apply()
    }

    fun addModel(provider: LlmProvider, model: String) {
        val m = model.trim()
        if (m.isBlank()) return
        val list = modelList(provider).toMutableList()
        if (m !in list) list.add(m)
        setModelList(provider, list)
    }

    fun removeModel(provider: LlmProvider, model: String) {
        setModelList(provider, modelList(provider).filter { it != model })
    }

    // ----- ElevenLabs quota tracking (10,000 chars/month by default) -----
    fun quotaThresholds(): QuotaThresholds = runCatching { quotaProvider() }.getOrElse { QuotaThresholds() }
    fun elevenLabsUsage(): Pair<String, Int> {
        val month = currentMonthKey()
        val storedMonth = prefs.getString("el_month", "") ?: ""
        if (storedMonth != month) {
            prefs.edit().putString("el_month", month).putInt("el_used", 0).apply()
            return month to 0
        }
        return month to prefs.getInt("el_used", 0)
    }

    fun addElevenLabsUsage(chars: Int) {
        val (month, used) = elevenLabsUsage()
        prefs.edit().putString("el_month", month).putInt("el_used", used + chars.coerceAtLeast(0)).apply()
    }

    fun elevenLabsQuotaRemaining(): Int = elevenLabsQuotaRemaining(quotaThresholds().elevenLabsMonthlyChars)

    fun elevenLabsQuotaRemaining(budget: Int): Int {
        val (_, used) = elevenLabsUsage()
        return (budget - used).coerceAtLeast(0)
    }

    // ----- Groq STT model -----
    fun groqSttModel(): String = prefs.getString("groq_stt_model", "whisper-large-v3") ?: "whisper-large-v3"

    fun setGroqSttModel(value: String) {
        prefs.edit().putString("groq_stt_model", value.trim().ifBlank { "whisper-large-v3" }).apply()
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
            lowMotion = prefs.getBoolean("low_motion", d.lowMotion),
            muted = prefs.getBoolean("muted", d.muted),
            proactiveEnabled = prefs.getBoolean("proactive_enabled", d.proactiveEnabled),
            proactiveIdleSeconds = prefs.getInt("proactive_idle_seconds", d.proactiveIdleSeconds),
            promptProfileId = prefs.getString("prompt_profile_id", d.promptProfileId) ?: d.promptProfileId
        )
    }

    private fun mutate(block: (AppSettings) -> AppSettings) { _settings.value = block(_settings.value) }

    fun setManualRouting(enabled: Boolean) { prefs.edit().putBoolean("manual_routing", enabled).apply(); mutate { it.copy(manualRouting = enabled) } }
    fun setManualProvider(provider: LlmProvider) { prefs.edit().putString("manual_provider", provider.id).apply(); mutate { it.copy(manualProvider = provider.id) } }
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
    fun setVoiceId(value: String) { prefs.edit().putString("voice_id", value).apply(); mutate { it.copy(voiceId = value) } }
    fun setVoiceModel(value: String) { prefs.edit().putString("voice_model", value).apply(); mutate { it.copy(voiceModel = value) } }
    fun setUseEmotionTags(enabled: Boolean) { prefs.edit().putBoolean("use_emotion_tags", enabled).apply(); mutate { it.copy(useEmotionTags = enabled) } }
    fun setLocalTtsFallback(enabled: Boolean) { prefs.edit().putBoolean("local_tts_fallback", enabled).apply(); mutate { it.copy(localTtsFallback = enabled) } }
    fun setAnimationIntensity(value: Float) { val v = value.coerceIn(0f, 1.5f); prefs.edit().putFloat("anim_intensity", v).apply(); mutate { it.copy(animationIntensity = v) } }
    fun setLipSyncSensitivity(value: Float) { val v = value.coerceIn(0.3f, 2.2f); prefs.edit().putFloat("lip_sensitivity", v).apply(); mutate { it.copy(lipSyncSensitivity = v) } }
    fun setIdleSway(enabled: Boolean) { prefs.edit().putBoolean("idle_sway", enabled).apply(); mutate { it.copy(idleSway = enabled) } }
    fun setLowMotion(enabled: Boolean) { prefs.edit().putBoolean("low_motion", enabled).apply(); mutate { it.copy(lowMotion = enabled) } }
    fun setMuted(muted: Boolean) { prefs.edit().putBoolean("muted", muted).apply(); mutate { it.copy(muted = muted) } }
    fun setProactiveEnabled(enabled: Boolean) { prefs.edit().putBoolean("proactive_enabled", enabled).apply(); mutate { it.copy(proactiveEnabled = enabled) } }
    fun setProactiveIdleSeconds(seconds: Int) {
        val v = seconds.coerceIn(15, 900)
        prefs.edit().putInt("proactive_idle_seconds", v).apply()
        mutate { it.copy(proactiveIdleSeconds = v) }
    }
    fun setPromptProfileId(id: String) {
        val v = id.trim().take(40)
        prefs.edit().putString("prompt_profile_id", v).apply()
        mutate { it.copy(promptProfileId = v) }
    }

    /** Last time the app-open greeting was shown, for the cross-launch cooldown. */
    fun lastProactiveGreetingAt(): Long = prefs.getLong("proactive_greeting_at", 0L)
    fun setLastProactiveGreetingAt(at: Long) { prefs.edit().putLong("proactive_greeting_at", at).apply() }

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

        private fun poolKey(provider: LlmProvider): String = "pool_" + provider.id
        private fun modelListKey(provider: LlmProvider): String = "models_" + provider.id

        private fun currentMonthKey(): String {
            val c = Calendar.getInstance()
            return "${c.get(Calendar.YEAR)}-${c.get(Calendar.MONTH) + 1}"
        }
    }
}