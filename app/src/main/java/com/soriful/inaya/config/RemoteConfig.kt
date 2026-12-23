// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya.config

import android.content.Context
import android.content.SharedPreferences
import com.soriful.inaya.automation.AutomationLog
import com.soriful.inaya.data.LlmProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** One optional prompt profile from the remote JSON config. */
data class PromptProfile(
    val id: String,
    val label: String,
    val instructions: String = "",
    val replyLanguage: String = ""
)

/** Quota thresholds that can be changed without rebuilding the APK. */
data class QuotaThresholds(
    val elevenLabsMonthlyChars: Int = 10000,
    val elevenLabsReserve: Int = 400
)

/** Last good remote config. Contains no secrets. */
data class RemoteConfigData(
    val version: Int = 1,
    val models: Map<LlmProvider, List<String>> = emptyMap(),
    val promptProfiles: List<PromptProfile> = emptyList(),
    val quota: QuotaThresholds = QuotaThresholds(),
    val fetchedAt: Long = 0L
) {
    val modelCount: Int get() = models.values.sumOf { it.size }
}

class RemoteConfigException(message: String) : Exception(message)

/**
 * Optional remote JSON config for model lists, prompt profiles and quota thresholds.
 * The config is stored locally after a successful fetch. No secrets are accepted or logged.
 * When the switch is off, local defaults and presets apply.
 */
class RemoteConfigManager(context: Context, private val client: OkHttpClient) {
    private val appContext = context.applicationContext
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val fetching = AtomicBoolean(false)

    private val _config = MutableStateFlow(loadSaved())
    val config: StateFlow<RemoteConfigData> = _config.asStateFlow()

    private val _url = MutableStateFlow(
        runCatching { prefs.getString(KEY_URL, "") }.getOrDefault("").orEmpty()
    )
    val url: StateFlow<String> = _url.asStateFlow()

    private val _enabled = MutableStateFlow(
        runCatching { prefs.getBoolean(KEY_ENABLED, false) }.getOrDefault(false)
    )
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _status = MutableStateFlow(initialStatus())
    val status: StateFlow<String> = _status.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private fun initialStatus(): String {
        if (!_enabled.value) {
            return "Off. Local model presets and quota defaults apply."
        }
        val saved = _config.value
        return if (saved.fetchedAt > 0L) {
            "Using saved remote config v${saved.version}: ${saved.modelCount} models, " +
                "${saved.promptProfiles.size} prompt profiles · ${timeLabel(saved.fetchedAt)}"
        } else {
            "On. Add an HTTPS URL and tap Fetch now."
        }
    }

    fun setUrl(value: String) {
        val clean = value.trim()
        _url.value = clean
        prefs.edit().putString(KEY_URL, clean).apply()
    }

    fun setEnabled(value: Boolean) {
        _enabled.value = value
        prefs.edit().putBoolean(KEY_ENABLED, value).apply()
        _status.value = if (value) {
            val saved = _config.value
            if (saved.fetchedAt > 0L) {
                "Using saved remote config v${saved.version}: ${saved.modelCount} models, " +
                    "${saved.promptProfiles.size} prompt profiles · ${timeLabel(saved.fetchedAt)}"
            } else {
                "On. Add an HTTPS URL and tap Fetch now."
            }
        } else {
            "Off. Local model presets and quota defaults apply."
        }
        AutomationLog.log(appContext, "Remote config ${if (value) "ON" else "OFF"}")
    }

    /** Remote model IDs for one provider, only while remote config is on. */
    fun modelsFor(provider: LlmProvider): List<String> =
        if (_enabled.value) _config.value.models[provider].orEmpty() else emptyList()

    /** Active prompt profile by ID, only while remote config is on. */
    fun profileFor(id: String): PromptProfile? {
        if (!_enabled.value || id.isBlank()) return null
        return _config.value.promptProfiles.firstOrNull { it.id == id }
    }

    /** Active quota thresholds, with local defaults while remote config is off. */
    fun thresholds(): QuotaThresholds =
        if (_enabled.value) _config.value.quota else QuotaThresholds()

    /** Fetches only when remote config is on, the URL is set, and the saved copy is old. */
    suspend fun fetchIfStale(maxAgeMs: Long = 6 * 60 * 60 * 1000L) {
        if (!_enabled.value) return
        if (_url.value.isBlank()) return
        val savedAt = _config.value.fetchedAt
        if (savedAt > 0L && System.currentTimeMillis() - savedAt < maxAgeMs) return
        fetchNow()
    }

    suspend fun fetchNow(): String {
        val rawUrl = _url.value.trim()
        if (!rawUrl.startsWith("https://", ignoreCase = true)) {
            return fail("Remote config needs an https:// URL.")
        }
        if (!fetching.compareAndSet(false, true)) return "Fetch already in progress."
        _loading.value = true
        _status.value = "Fetching remote config…"
        return try {
            val text = withContext(Dispatchers.IO) { download(rawUrl) }
            val parsed = withContext(Dispatchers.IO) { parse(JSONObject(text)) }
            val saved = parsed.copy(fetchedAt = System.currentTimeMillis())
            prefs.edit().putString(KEY_CONFIG, serialize(saved)).apply()
            _config.value = saved
            val msg = "Loaded remote config v${saved.version}: ${saved.modelCount} models, " +
                "${saved.promptProfiles.size} prompt profiles, quota " +
                "${saved.quota.elevenLabsMonthlyChars} chars/month."
            _status.value = "$msg · ${timeLabel(saved.fetchedAt)}"
            AutomationLog.log(
                appContext,
                "Remote config updated: v${saved.version} (${saved.modelCount} models, ${saved.promptProfiles.size} profiles)"
            )
            msg
        } catch (e: RemoteConfigException) {
            fail(e.message ?: "Remote config error.")
        } catch (e: Exception) {
            fail("Could not fetch remote config: ${e.message?.take(80) ?: e.javaClass.simpleName}")
        } finally {
            fetching.set(false)
            _loading.value = false
        }
    }

    private fun fail(message: String): String {
        _status.value = message
        AutomationLog.log(appContext, message.take(160))
        return message
    }

    private fun download(url: String): String {
        val http = client.newBuilder()
            .callTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .get()
            .build()
        http.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw RemoteConfigException("Server returned HTTP ${resp.code}.")
            val body = resp.body ?: throw RemoteConfigException("Empty response.")
            if (body.contentLength() > MAX_BYTES) throw RemoteConfigException("Config file is too large (max 64 KB).")
            val text = body.string()
            if (text.length > MAX_BYTES) throw RemoteConfigException("Config file is too large (max 64 KB).")
            return text
        }
    }

    private fun parse(root: JSONObject): RemoteConfigData {
        rejectSecrets(root)
        val version = root.optInt("version", 1).coerceIn(1, 1000)

        val models = LinkedHashMap<LlmProvider, List<String>>()
        val modelsObj = root.optJSONObject("models")
        if (modelsObj != null) {
            LlmProvider.entries.forEach { provider ->
                val arr = modelsObj.optJSONArray(provider.id) ?: return@forEach
                val list = LinkedHashSet<String>()
                for (i in 0 until minOf(arr.length(), 50)) {
                    val m = arr.optString(i).trim()
                    if (m.length in 2..120 && MODEL_ID.matches(m)) list.add(m)
                }
                if (list.isNotEmpty()) models[provider] = list.toList()
            }
        }

        val profiles = ArrayList<PromptProfile>()
        val profilesArr = root.optJSONArray("promptProfiles") ?: root.optJSONArray("prompts")
        if (profilesArr != null) {
            val seen = HashSet<String>()
            for (i in 0 until minOf(profilesArr.length(), 20)) {
                val o = profilesArr.optJSONObject(i) ?: continue
                val id = o.optString("id").trim().lowercase(Locale.ROOT)
                if (!PROFILE_ID.matches(id) || !seen.add(id)) continue
                val label = o.optString("label").trim().ifBlank { id }.take(60)
                val instructions = (o.optString("instructions").ifBlank { o.optString("systemPrompt") })
                    .trim().take(1200)
                val replyLanguage = o.optString("replyLanguage").trim().take(40)
                if (instructions.isBlank() && replyLanguage.isBlank()) continue
                profiles.add(PromptProfile(id, label, instructions, replyLanguage))
            }
        }

        val quotaObj = root.optJSONObject("quota") ?: root.optJSONObject("thresholds")
        val defaults = QuotaThresholds()
        val quota = if (quotaObj != null) {
            QuotaThresholds(
                elevenLabsMonthlyChars = quotaObj
                    .optInt("elevenLabsMonthlyChars", defaults.elevenLabsMonthlyChars)
                    .coerceIn(1000, 10_000_000),
                elevenLabsReserve = quotaObj
                    .optInt("elevenLabsReserve", defaults.elevenLabsReserve)
                    .coerceIn(0, 5000)
            )
        } else {
            defaults
        }

        if (modelsObj == null && profilesArr == null && quotaObj == null) {
            throw RemoteConfigException("Config has no models, promptProfiles or quota section.")
        }
        return RemoteConfigData(version, models, profiles, quota)
    }

    /** Rejects secret-looking fields at any depth so keys never travel in remote config. */
    private fun rejectSecrets(value: Any?) {
        when (value) {
            is JSONObject -> {
                val keys = value.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    if (SECRET_KEY.containsMatchIn(key)) {
                        throw RemoteConfigException("Remote config must not contain secrets. Remove key fields.")
                    }
                    rejectSecrets(value.opt(key))
                }
            }
            is JSONArray -> {
                for (i in 0 until value.length()) rejectSecrets(value.opt(i))
            }
        }
    }

    private fun serialize(data: RemoteConfigData): String {
        val root = JSONObject()
        root.put("version", data.version)
        root.put("fetchedAt", data.fetchedAt)
        val models = JSONObject()
        data.models.forEach { (provider, list) -> models.put(provider.id, JSONArray(list)) }
        root.put("models", models)
        root.put("promptProfiles", JSONArray().apply {
            data.promptProfiles.forEach { p ->
                put(
                    JSONObject()
                        .put("id", p.id)
                        .put("label", p.label)
                        .put("instructions", p.instructions)
                        .put("replyLanguage", p.replyLanguage)
                )
            }
        })
        root.put(
            "quota",
            JSONObject()
                .put("elevenLabsMonthlyChars", data.quota.elevenLabsMonthlyChars)
                .put("elevenLabsReserve", data.quota.elevenLabsReserve)
        )
        return root.toString()
    }

    private fun loadSaved(): RemoteConfigData {
        val raw = runCatching { prefs.getString(KEY_CONFIG, null) }.getOrNull() ?: return RemoteConfigData()
        return runCatching {
            val root = JSONObject(raw)
            val models = LinkedHashMap<LlmProvider, List<String>>()
            root.optJSONObject("models")?.let { mobj ->
                LlmProvider.entries.forEach { provider ->
                    val arr = mobj.optJSONArray(provider.id) ?: return@forEach
                    val list = (0 until arr.length()).mapNotNull { i ->
                        arr.optString(i).trim().takeIf { it.isNotBlank() }
                    }
                    if (list.isNotEmpty()) models[provider] = list
                }
            }
            val profiles = ArrayList<PromptProfile>()
            root.optJSONArray("promptProfiles")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").trim()
                    if (id.isBlank()) continue
                    profiles.add(
                        PromptProfile(
                            id = id,
                            label = o.optString("label").ifBlank { id },
                            instructions = o.optString("instructions"),
                            replyLanguage = o.optString("replyLanguage")
                        )
                    )
                }
            }
            val q = root.optJSONObject("quota")
            val quota = QuotaThresholds(
                elevenLabsMonthlyChars = q?.optInt("elevenLabsMonthlyChars", 10000)?.coerceIn(1000, 10_000_000) ?: 10000,
                elevenLabsReserve = q?.optInt("elevenLabsReserve", 400)?.coerceIn(0, 5000) ?: 400
            )
            RemoteConfigData(
                version = root.optInt("version", 1),
                models = models,
                promptProfiles = profiles,
                quota = quota,
                fetchedAt = root.optLong("fetchedAt", 0L)
            )
        }.getOrDefault(RemoteConfigData())
    }

    private fun timeLabel(at: Long): String =
        SimpleDateFormat("d MMM yyyy, HH:mm", Locale.US).format(Date(at))

    companion object {
        private const val PREFS = "inaya_remote_config"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_URL = "url"
        private const val KEY_CONFIG = "config"
        private const val MAX_BYTES = 64 * 1024

        private val MODEL_ID = Regex("^[A-Za-z0-9._:/-]{2,120}$")
        private val PROFILE_ID = Regex("^[a-z0-9_-]{1,40}$")
        private val SECRET_KEY = Regex(
            "(?i)(api[_-]?key|secret|token|password|passwd|authorization|bearer|private[_-]?key|credential)"
        )
    }
}
