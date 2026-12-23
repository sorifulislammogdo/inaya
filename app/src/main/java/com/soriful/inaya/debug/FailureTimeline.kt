// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya.debug

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** One recorded action or API failure with the screen state at that moment. */
data class FailureEntry(
    val at: Long,
    val kind: String,
    val title: String,
    val detail: String,
    val screenPackage: String = "",
    val screenText: String = "",
    val provider: String = "",
    val model: String = "",
    val keyMask: String = ""
) {
    val timeLabel: String get() = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(at))

    fun summary(): String {
        val parts = ArrayList<String>()
        parts.add("$timeLabel · $kind · $title")
        if (provider.isNotBlank() || model.isNotBlank()) {
            val target = listOf(provider, model).filter { it.isNotBlank() }.joinToString(" · ")
            parts.add("target: $target" + if (keyMask.isNotBlank()) " · key $keyMask" else "")
        }
        if (screenPackage.isNotBlank()) parts.add("screen: $screenPackage")
        if (detail.isNotBlank()) parts.add(detail.take(240))
        if (screenText.isNotBlank()) parts.add("last screen text: ${screenText.take(160)}")
        return parts.joinToString("\n")
    }
}

/**
 * Rolling Action & API Failure Timeline. Keeps the latest 40 failures on device.
 * API key values are never stored or logged; only a masked last-4 hint is kept.
 */
object FailureTimeline {
    private const val PREFS = "inaya_failure_timeline"
    private const val KEY_ENTRIES = "entries"
    private const val MAX_ENTRIES = 40

    private val lock = Any()
    private val _entries = MutableStateFlow<List<FailureEntry>>(emptyList())
    val entries: StateFlow<List<FailureEntry>> = _entries.asStateFlow()

    @Volatile
    private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
        load()
    }

    private fun load() {
        val ctx = appContext ?: return
        val raw = runCatching {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_ENTRIES, null)
        }.getOrNull() ?: return
        val list = runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                FailureEntry(
                    at = o.optLong("at", 0L),
                    kind = o.optString("kind").ifBlank { "Event" },
                    title = o.optString("title"),
                    detail = o.optString("detail"),
                    screenPackage = o.optString("screenPackage"),
                    screenText = o.optString("screenText"),
                    provider = o.optString("provider"),
                    model = o.optString("model"),
                    keyMask = o.optString("keyMask")
                )
            }
        }.getOrDefault(emptyList())
        synchronized(lock) { _entries.value = list.takeLast(MAX_ENTRIES) }
    }

    private fun save(entries: List<FailureEntry>) {
        val ctx = appContext ?: return
        val arr = JSONArray()
        entries.forEach { e ->
            arr.put(
                JSONObject()
                    .put("at", e.at)
                    .put("kind", e.kind)
                    .put("title", e.title)
                    .put("detail", e.detail.take(400))
                    .put("screenPackage", e.screenPackage.take(120))
                    .put("screenText", e.screenText.take(300))
                    .put("provider", e.provider.take(60))
                    .put("model", e.model.take(120))
                    .put("keyMask", e.keyMask.take(12))
            )
        }
        runCatching {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_ENTRIES, arr.toString()).apply()
        }
    }

    fun maskKey(apiKey: String): String {
        val t = apiKey.trim()
        return if (t.length <= 4) "••••" else "••••" + t.takeLast(4)
    }

    /** Records an LLM/provider API failure (429, timeout, auth, network). */
    fun recordApiFailure(provider: String, model: String, apiKey: String, reason: String, code: Int? = null) {
        val title = when {
            code == 429 -> "Rate limit (429)"
            code == 401 || code == 403 -> "Auth error (${code})"
            code != null && code in 400..499 -> "HTTP $code"
            code != null && code >= 500 -> "Server error ($code)"
            reason.contains("timeout", ignoreCase = true) -> "Timeout"
            reason.contains("network", ignoreCase = true) || reason.contains("DNS", ignoreCase = true) -> "Network error"
            else -> "API error"
        }
        record(
            kind = "API",
            title = title,
            detail = reason.take(200),
            provider = provider,
            model = model,
            keyMask = maskKey(apiKey)
        )
    }

    /** Records an automation action failure or selector miss. */
    fun recordActionFailure(action: String, message: String) {
        val selectorMiss = SELECTOR_HINT.any { message.contains(it, ignoreCase = true) }
        val title = when {
            selectorMiss -> "Selector miss"
            message.contains("timeout", ignoreCase = true) -> "Step timeout"
            else -> "Action failed"
        }
        record(kind = "Action", title = title, detail = "$action: ${message.take(220)}")
    }

    fun recordVoiceFailure(message: String) {
        record(kind = "Voice", title = "Voice fallback", detail = message.take(220))
    }

    fun record(kind: String, title: String, detail: String, provider: String = "", model: String = "", keyMask: String = "") {
        val (pkg, text) = captureScreenState()
        val entry = FailureEntry(
            at = System.currentTimeMillis(),
            kind = kind,
            title = title,
            detail = detail,
            screenPackage = pkg,
            screenText = text,
            provider = provider,
            model = model,
            keyMask = keyMask
        )
        synchronized(lock) {
            val updated = (_entries.value + entry).takeLast(MAX_ENTRIES)
            _entries.value = updated
            save(updated)
        }
    }

    fun clear() {
        synchronized(lock) {
            _entries.value = emptyList()
            save(emptyList())
        }
    }

    private fun captureScreenState(): Pair<String, String> {
        val pkg = runCatching {
            com.soriful.inaya.profiles.ForegroundAppTracker.foregroundPackage.value.orEmpty()
        }.getOrDefault("")
        val text = runCatching {
            com.soriful.inaya.accessibility.InayaAccessibilityService.instance?.readScreenText().orEmpty()
        }.getOrDefault("")
        return pkg to text.trim().take(200)
    }

    private val SELECTOR_HINT = listOf(
        "Text not found on screen",
        "Text has no tappable area",
        "No text field is focused",
        "App not found",
        "Accessibility service is off"
    )
}
