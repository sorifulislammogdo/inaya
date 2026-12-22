// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya.llm

import android.os.SystemClock
import com.soriful.inaya.config.RemoteConfigManager
import com.soriful.inaya.data.ChatMessage
import com.soriful.inaya.data.LlmProvider
import com.soriful.inaya.data.LlmReply
import com.soriful.inaya.data.ReplyParser
import com.soriful.inaya.data.SettingsRepository
import com.soriful.inaya.debug.FailureTimeline
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class LlmException(message: String) : Exception(message)

private class HttpFailure(val code: Int, val detail: String) : Exception("HTTP $code: $detail")

/**
 * BYOK multi-provider engine: Google Gemini, OpenRouter and Groq.
 * Auto mode uses the last healthy provider first, then other configured providers,
 * and fails over on 429 / timeout / network / auth errors.
 */
class LlmEngine(
    private val settings: SettingsRepository,
    private val client: OkHttpClient,
    private val remoteConfig: RemoteConfigManager? = null
) {

    data class Candidate(val provider: LlmProvider, val model: String, val apiKey: String) {
        val key: String get() = "${provider.id}:$model:${apiKey.take(6)}"
    }

    data class Attempt(val provider: String, val model: String, val ok: Boolean, val latencyMs: Long, val message: String)

    data class TestOutcome(val attempts: List<Attempt>, val picked: Candidate?, val message: String)

    private data class Health(var failures: Int = 0, var cooldownUntil: Long = 0L, var lastLatency: Long = 0L)

    private val health = ConcurrentHashMap<String, Health>()
    private val lastGood = AtomicReference<Candidate?>(null)

    init {
        val s = settings.value
        if (s.lastGoodProvider.isNotBlank() && s.lastGoodModel.isNotBlank()) {
            val p = LlmProvider.fromId(s.lastGoodProvider)
            val key = settings.enabledKeys(p).firstOrNull().orEmpty()
            if (key.isNotEmpty()) lastGood.set(Candidate(p, s.lastGoodModel, key))
        }
    }

    fun keyFor(provider: LlmProvider): String =
        settings.enabledKeys(provider).firstOrNull().orEmpty()

    fun hasKey(provider: LlmProvider): Boolean = settings.enabledKeys(provider).isNotEmpty()

    fun hasAnyKey(): Boolean = LlmProvider.entries.any { hasKey(it) }

    /** Ordered list of provider/model/key candidates. Manual override goes first, then auto order. */
    fun candidates(): List<Candidate> {
        val s = settings.value
        val ordered = ArrayList<Candidate>()
        fun addProvider(p: LlmProvider) {
            val keys = settings.enabledKeys(p)
            if (keys.isEmpty()) return
            // Active model first, then every other saved model for this provider.
            val models = LinkedHashSet<String>()
            models.add(s.modelFor(p))
            settings.modelList(p).forEach { if (it.isNotBlank()) models.add(it.trim()) }
            remoteConfig?.modelsFor(p).orEmpty().forEach { if (it.isNotBlank()) models.add(it.trim()) }
            for (m in models) {
                for (k in keys) {
                    if (ordered.none { it.provider == p && it.apiKey == k && it.model == m }) {
                        ordered.add(Candidate(p, m, k))
                    }
                }
            }
        }
        if (s.manualRouting) {
            addProvider(LlmProvider.fromId(s.manualProvider))
        } else {
            lastGood.get()?.let { lg ->
                if (settings.enabledKeys(lg.provider).contains(lg.apiKey)) {
                    if (ordered.none { it.provider == lg.provider && it.apiKey == lg.apiKey && it.model == lg.model }) {
                        ordered.add(lg)
                    }
                }
            }
        }
        val now = SystemClock.elapsedRealtime()
        LlmProvider.entries
            .filter { hasKey(it) }
            .sortedWith(
                compareBy(
                    { if ((health[it.id]?.cooldownUntil ?: 0L) > now) 1 else 0 },
                    { health[it.id]?.failures ?: 0 },
                    { health[it.id]?.lastLatency ?: 0L }
                )
            )
            .forEach { addProvider(it) }
        return ordered
    }

    /** Sends a tiny prompt to each provider in order and remembers the first one that works. */
    suspend fun testAndAutoSelect(): TestOutcome {
        val cands = candidates()
        if (cands.isEmpty()) {
            return TestOutcome(emptyList(), null, "No API key saved yet. Add a Gemini, OpenRouter or Groq key above.")
        }
        val attempts = ArrayList<Attempt>()
        val fast = client.newBuilder()
            .callTimeout(25, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()
        var picked: Candidate? = null
        for (c in cands) {
            val start = SystemClock.elapsedRealtime()
            try {
                val text = withContext(Dispatchers.IO) {
                    request(fast, c, "You are a connection tester. Reply with the single word OK.", emptyList(), "Reply with OK.", 12)
                }
                val latency = SystemClock.elapsedRealtime() - start
                if (text.isBlank()) throw HttpFailure(502, "Empty response")
                val h = health.computeIfAbsent(c.key) { Health() }
                h.failures = 0
                h.cooldownUntil = 0L
                h.lastLatency = latency
                lastGood.set(c)
                settings.setLastGood(c.provider.id, c.model)
                attempts.add(Attempt(c.provider.label, c.model, true, latency, "OK"))
                picked = c
                break
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val latency = SystemClock.elapsedRealtime() - start
                val h = health.computeIfAbsent(c.key) { Health() }
                h.failures += 1
                h.cooldownUntil = SystemClock.elapsedRealtime() + 30_000L
                val reason = describe(e)
                FailureTimeline.recordApiFailure(c.provider.label, c.model, c.apiKey, reason, (e as? HttpFailure)?.code)
                attempts.add(Attempt(c.provider.label, c.model, false, latency, reason))
            }
        }
        val message = if (picked != null) {
            "Selected ${picked.provider.label} · ${picked.model}"
        } else {
            "All providers failed. Check your keys and network, then try again."
        }
        return TestOutcome(attempts, picked, message)
    }

    /** Generates a reply with automatic failover across all configured providers. */
    suspend fun generate(
        system: String,
        history: List<ChatMessage>,
        userText: String,
        maxTokens: Int = 900
    ): LlmReply {
        val cands = candidates()
        if (cands.isEmpty()) {
            throw LlmException("No API key saved. Open Settings → LLM and add a Gemini, OpenRouter or Groq key.")
        }
        val errors = ArrayList<String>()
        for (c in cands) {
            val start = SystemClock.elapsedRealtime()
            try {
                val raw = withContext(Dispatchers.IO) { request(client, c, system, history, userText, maxTokens) }
                val text = raw.trim()
                if (text.isEmpty() || text.equals("null", ignoreCase = true) || text.equals("undefined", ignoreCase = true)) throw HttpFailure(502, "Empty response")
                val latency = SystemClock.elapsedRealtime() - start
                val h = health.computeIfAbsent(c.key) { Health() }
                h.failures = 0
                h.cooldownUntil = 0L
                h.lastLatency = latency
                lastGood.set(c)
                settings.setLastGood(c.provider.id, c.model)
                val (emotion, _) = ReplyParser.splitEmotion(text)
                return LlmReply(
                    text = text,
                    emotion = emotion,
                    provider = c.provider.label,
                    model = c.model,
                    latencyMs = latency
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val code = (e as? HttpFailure)?.code
                val h = health.computeIfAbsent(c.key) { Health() }
                h.failures += 1
                h.cooldownUntil = SystemClock.elapsedRealtime() + when {
                    code == 429 -> 60_000L
                    code == 401 || code == 403 -> 300_000L
                    code != null && code in 400..499 -> 120_000L
                    else -> 20_000L
                }
                val reason = describe(e)
                FailureTimeline.recordApiFailure(c.provider.label, c.model, c.apiKey, reason, code)
                errors.add("${c.provider.label} (${c.model}): $reason")
            }
        }
        throw LlmException("Inaya could not reach any AI provider.\n" + errors.joinToString("\n"))
    }

    /** Small helper for background tasks such as conversation summaries. Returns null on failure. */
    suspend fun complete(system: String, prompt: String, maxTokens: Int = 260): String? {
        return try {
            val reply = generate(system, emptyList(), prompt, maxTokens)
            val (_, body) = ReplyParser.splitEmotion(reply.text)
            ReplyParser.stripTags(body)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    // ------------------------------------------------------------------
    // HTTP requests
    // ------------------------------------------------------------------
    private fun request(
        http: OkHttpClient,
        c: Candidate,
        system: String,
        history: List<ChatMessage>,
        userText: String,
        maxTokens: Int
    ): String {
        val key = c.apiKey
        val req = when (c.provider) {
            LlmProvider.GEMINI -> geminiRequest(c.model, key, system, history, userText, maxTokens)
            LlmProvider.OPENROUTER -> openAiRequest(
                "https://openrouter.ai/api/v1/chat/completions", c.model, key, system, history, userText, maxTokens, openRouter = true
            )
            LlmProvider.GROQ -> openAiRequest(
                "https://api.groq.com/openai/v1/chat/completions", c.model, key, system, history, userText, maxTokens, openRouter = false
            )
        }
        http.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw HttpFailure(resp.code, extractError(raw, resp.message))
            }
            return when (c.provider) {
                LlmProvider.GEMINI -> parseGemini(raw)
                else -> parseOpenAi(raw)
            }
        }
    }

    private fun geminiRequest(
        model: String,
        key: String,
        system: String,
        history: List<ChatMessage>,
        userText: String,
        maxTokens: Int
    ): Request {
        val contents = JSONArray()
        history.forEach { h ->
            contents.put(
                JSONObject()
                    .put("role", if (h.role == "assistant") "model" else "user")
                    .put("parts", JSONArray().put(JSONObject().put("text", h.content)))
            )
        }
        contents.put(
            JSONObject()
                .put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", userText)))
        )
        val body = JSONObject()
            .put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            .put("contents", contents)
            .put(
                "generationConfig",
                JSONObject()
                    .put("temperature", 0.85)
                    .put("topP", 0.95)
                    .put("maxOutputTokens", maxTokens)
            )
        val url = "https://generativelanguage.googleapis.com/v1beta/models/${model.trim()}:generateContent"
        return Request.Builder()
            .url(url)
            .header("x-goog-api-key", key)
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody(JSON_MEDIA))
            .build()
    }

    private fun openAiRequest(
        url: String,
        model: String,
        key: String,
        system: String,
        history: List<ChatMessage>,
        userText: String,
        maxTokens: Int,
        openRouter: Boolean
    ): Request {
        val messages = JSONArray()
        messages.put(JSONObject().put("role", "system").put("content", system))
        history.forEach { h ->
            messages.put(JSONObject().put("role", if (h.role == "assistant") "assistant" else "user").put("content", h.content))
        }
        messages.put(JSONObject().put("role", "user").put("content", userText))
        val body = JSONObject()
            .put("model", model.trim())
            .put("messages", messages)
            .put("temperature", 0.85)
            .put("top_p", 0.95)
            .put("max_tokens", maxTokens)
            .put("stream", false)
        val builder = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $key")
            .header("Content-Type", "application/json")
        if (openRouter) {
            builder.header("HTTP-Referer", "https://github.com/sorifulislammogdo/inaya")
            builder.header("X-Title", "Inaya")
        }
        return builder.post(body.toString().toRequestBody(JSON_MEDIA)).build()
    }

    private fun parseGemini(raw: String): String {
        val root = runCatching { JSONObject(raw) }.getOrElse { throw HttpFailure(502, "Invalid JSON from Gemini") }
        val candidates = root.optJSONArray("candidates")
        if (candidates == null || candidates.length() == 0) {
            val block = root.optJSONObject("promptFeedback")?.optString("blockReason").orEmpty()
            throw HttpFailure(502, if (block.isNotBlank()) "Response blocked: $block" else "No reply from Gemini")
        }
        val parts = candidates.getJSONObject(0).optJSONObject("content")?.optJSONArray("parts")
        val sb = StringBuilder()
        if (parts != null) {
            for (i in 0 until parts.length()) {
                val t = parts.optJSONObject(i)?.optString("text")?.trim().orEmpty()
                if (t.isNotEmpty() && !t.equals("null", ignoreCase = true) && !t.equals("undefined", ignoreCase = true)) sb.append(t)
            }
        }
        return sb.toString().trim()
    }

    private fun parseOpenAi(raw: String): String {
        val root = runCatching { JSONObject(raw) }.getOrElse { throw HttpFailure(502, "Invalid JSON from provider") }
        val err = root.optJSONObject("error")
        if (err != null) throw HttpFailure(502, err.optString("message").take(200))
        val choices = root.optJSONArray("choices")
        if (choices == null || choices.length() == 0) throw HttpFailure(502, "No reply from provider")
        val msg = choices.getJSONObject(0).optJSONObject("message")
        val content = msg?.optString("content").orEmpty().trim()
        if (content.equals("null", ignoreCase = true) || content.equals("undefined", ignoreCase = true)) return ""
        return content
    }

    private fun extractError(raw: String, fallback: String): String {
        val parsed = runCatching {
            val o = JSONObject(raw)
            when {
                o.optJSONObject("error") != null -> {
                    val e = o.optJSONObject("error")
                    e?.optString("message").orEmpty().ifBlank { e?.optString("status").orEmpty() }
                }
                o.has("error") && !o.isNull("error") -> o.optString("error")
                o.has("detail") -> {
                    val d = o.opt("detail")
                    if (d is JSONArray) d.optJSONObject(0)?.optString("msg").orEmpty() else d?.toString().orEmpty()
                }
                else -> o.optString("message")
            }
        }.getOrNull()
        return parsed?.trim()?.takeIf { it.isNotBlank() }?.take(180) ?: fallback.ifBlank { raw.take(120) }
    }

    private fun describe(e: Exception): String = when (e) {
        is HttpFailure -> when (e.code) {
            429 -> "rate limit (429)"
            401, 403 -> "invalid API key (${e.code})"
            404 -> "model not found (404)"
            else -> "HTTP ${e.code}" + if (e.detail.isNotBlank()) ": ${e.detail}" else ""
        }
        is SocketTimeoutException -> "timeout"
        is java.net.UnknownHostException -> "no network / DNS error"
        is IOException -> "network error (${e.message ?: e.javaClass.simpleName})"
        else -> e.message ?: e.javaClass.simpleName
    }

    companion object {
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    }
}
