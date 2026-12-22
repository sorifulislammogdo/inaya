// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya.notifications

import android.content.Context
import android.net.Uri
import androidx.core.app.NotificationManagerCompat
import com.soriful.inaya.automation.AutomationLog
import com.soriful.inaya.llm.LlmEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Strict privacy guard. Any text or notification that looks like an OTP, password,
 * banking or payment content is blocked from capture and from every quick action.
 */
object SensitivityGuard {
    private val otpRegex = Regex(
        "(?i)\\b(otp|one[- ]time(?:\\s+(?:code|password|pin))?|verification code|verify code|" +
            "passcode|login code|security code|auth(?:entication)? code|confirmation code|2fa)\\b" +
            "|ওটিপি|ভেরিফিকেশন কোড|নিরাপত্তা কোড|লগইন কোড"
    )
    private val codeWordRegex = Regex(
        "(?i)\\b(otp|one[- ]time|code|passcode|pin|password|2fa)\\b|ওটিপি|কোড|পিন|পাসওয়ার্ড"
    )
    private val fourToEightDigits = Regex("\\b\\d{4,8}\\b")
    private val passwordRegex = Regex(
        "(?i)\\b(password|passcode|pin|pincode|login credentials|cvv|cvc|card number|" +
            "credit card|debit card|account number|routing number|iban|ssn|social security|" +
            "seed phrase|recovery phrase|private key|expiry date|expiration date)\\b" +
            "|পাসওয়ার্ড|পিন|কার্ড নম্বর|অ্যাকাউন্ট নম্বর"
    )
    private val bankingRegex = Regex(
        "(?i)\\b(bank|banking|bkash|bikash|nagad|rocket|upay|paypal|stripe|payment|wallet|" +
            "upi|visa|mastercard|send money|cash out|add money|top up|transfer|balance|" +
            "transaction|debited|credited|withdraw|deposit|bill payment|invoice due)\\b" +
            "|ব্যাংক|পেমেন্ট|টাকা|ব্যালেন্স|লেনদেন|বিকাশ|নগদ|কার্ড"
    )
    private val sensitivePackageHints = listOf(
        "bank", "wallet", "bkash", "nagad", "rocket", "upay", "pay", "authenticator",
        "password", "keepass", "bitwarden", "1password", "lastpass", "twofa", "otp"
    )

    /** Returns a short block reason, or null when the content is safe for quick actions. */
    fun reasonFor(
        text: String,
        title: String = "",
        packageName: String? = null,
        category: String? = null
    ): String? {
        val combined = (title + "\n" + text).trim()
        if (category?.contains("otp", ignoreCase = true) == true) return "OTP notification"
        if (category?.equals("security", ignoreCase = true) == true) return "security notification"
        val pkg = packageName.orEmpty().lowercase()
        if (pkg.isNotBlank() && sensitivePackageHints.any { pkg.contains(it) }) {
            return "banking, payment or security app"
        }
        if (otpRegex.containsMatchIn(combined)) return "OTP or verification code"
        if (codeWordRegex.containsMatchIn(combined) && fourToEightDigits.containsMatchIn(combined)) {
            return "OTP or verification code"
        }
        if (passwordRegex.containsMatchIn(combined)) return "password or payment field"
        if (bankingRegex.containsMatchIn(combined)) return "banking or payment content"
        return null
    }

    fun isSensitive(text: String, title: String = "", packageName: String? = null, category: String? = null): Boolean =
        reasonFor(text, title, packageName, category) != null
}

/** One notification source with its per-source allow/block rule. Unknown sources start blocked. */
data class NotificationSource(
    val packageName: String,
    val label: String,
    val allowed: Boolean
)

/** One captured notification or clipboard text, kept in memory only. */
data class CapturedItem(
    val sourcePackage: String,
    val sourceLabel: String,
    val text: String,
    val fromNotification: Boolean,
    val capturedAt: Long = System.currentTimeMillis()
) {
    val kindLabel: String get() = if (fromNotification) "notification" else "clipboard"
    val timeLabel: String get() = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(capturedAt))
}

/**
 * Opt-in notification and clipboard intelligence.
 * Stores only per-source allow/block rules on disk. Captured text stays in memory
 * and is never written to disk. Sensitive content is blocked before capture.
 */
object NotificationIntel {
    private const val PREFS = "inaya_notification_intel"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_SOURCES = "sources"
    private const val MAX_TEXT = 4000

    private val _enabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _sources = MutableStateFlow<List<NotificationSource>>(emptyList())
    val sources: StateFlow<List<NotificationSource>> = _sources.asStateFlow()

    private val _latest = MutableStateFlow<CapturedItem?>(null)
    val latest: StateFlow<CapturedItem?> = _latest.asStateFlow()

    private val _status = MutableStateFlow("Off. Turn on to use quick actions for allowed notifications and clipboard text.")
    val status: StateFlow<String> = _status.asStateFlow()

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun sync(context: Context) {
        val p = prefs(context)
        _enabled.value = runCatching { p.getBoolean(KEY_ENABLED, false) }.getOrDefault(false)
        _sources.value = loadSources(context)
    }

    fun isEnabled(context: Context): Boolean =
        runCatching { prefs(context).getBoolean(KEY_ENABLED, false) }.getOrDefault(false)

    fun setEnabled(context: Context, value: Boolean) {
        val app = context.applicationContext
        prefs(app).edit().putBoolean(KEY_ENABLED, value).apply()
        _enabled.value = value
        if (!value) {
            _latest.value = null
            _status.value = "Off. Turn on to use quick actions for allowed notifications and clipboard text."
            AutomationLog.log(app, "Notification & clipboard intelligence OFF")
        } else {
            _status.value = "On. Allow sources below. OTP, password and banking/payment content is always blocked."
            AutomationLog.log(app, "Notification & clipboard intelligence ON")
        }
    }

    fun setStatus(message: String) {
        _status.value = message
    }

    fun isListenerEnabled(context: Context): Boolean = runCatching {
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
    }.getOrDefault(false)

    private fun loadSources(context: Context): List<NotificationSource> {
        val raw = runCatching { prefs(context).getString(KEY_SOURCES, "[]") }.getOrNull() ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val pkg = o.optString("package").trim()
                if (pkg.isEmpty()) null else NotificationSource(
                    packageName = pkg,
                    label = o.optString("label").ifBlank { pkg },
                    allowed = o.optBoolean("allowed", false)
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun saveSources(context: Context, sources: List<NotificationSource>) {
        val arr = JSONArray()
        sources.forEach { s ->
            arr.put(
                JSONObject()
                    .put("package", s.packageName)
                    .put("label", s.label)
                    .put("allowed", s.allowed)
            )
        }
        prefs(context).edit().putString(KEY_SOURCES, arr.toString()).apply()
        _sources.value = sources
    }

    private fun appLabel(context: Context, packageName: String): String = runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
    }.getOrDefault(packageName)

    private fun registerSource(context: Context, packageName: String): NotificationSource {
        val current = loadSources(context)
        val existing = current.firstOrNull { it.packageName.equals(packageName, ignoreCase = true) }
        if (existing != null) return existing
        val added = NotificationSource(
            packageName = packageName,
            label = appLabel(context, packageName),
            allowed = false
        )
        saveSources(context, current + added)
        AutomationLog.log(context, "New source ${added.label} ($packageName): quick actions blocked until you allow it")
        return added
    }

    fun setSourceAllowed(context: Context, packageName: String, allowed: Boolean) {
        val current = loadSources(context)
        val updated = current.map {
            if (it.packageName.equals(packageName, ignoreCase = true)) it.copy(allowed = allowed) else it
        }
        saveSources(context, updated)
        val label = updated.firstOrNull { it.packageName.equals(packageName, ignoreCase = true) }?.label ?: packageName
        AutomationLog.log(context, "Source $label ($packageName): quick actions ${if (allowed) "ALLOWED" else "BLOCKED"}")
        if (!allowed && _latest.value?.sourcePackage.equals(packageName, ignoreCase = true)) {
            _latest.value = null
        }
    }

    /** Called by the opt-in notification listener for every posted notification. */
    fun onNotification(
        context: Context,
        packageName: String,
        title: String,
        text: String,
        category: String?
    ) {
        val app = context.applicationContext
        if (packageName.isBlank() || packageName == app.packageName) return
        val source = registerSource(app, packageName)
        if (!isEnabled(app)) return
        val body = text.trim()
        if (body.isEmpty()) return

        val reason = SensitivityGuard.reasonFor(text = body, title = title, packageName = packageName, category = category)
        if (reason != null) {
            val msg = "Blocked sensitive notification from ${source.label} ($reason)"
            AutomationLog.log(app, msg)
            _status.value = msg
            return
        }
        if (!source.allowed) {
            val msg = "Blocked notification from ${source.label} (source not allowed)"
            AutomationLog.log(app, msg)
            _status.value = msg
            return
        }
        val clean = (if (title.isBlank()) "" else "$title: ") + body
        _latest.value = CapturedItem(
            sourcePackage = packageName,
            sourceLabel = source.label,
            text = clean.take(MAX_TEXT),
            fromNotification = true
        )
        _status.value = "Captured notification from ${source.label} · quick actions ready"
        AutomationLog.log(app, "Captured notification from ${source.label} · quick actions ready")
    }

    /** Called when the app is in front and the clipboard changes, or from the manual read button. */
    fun onClipboard(context: Context, text: String) {
        val app = context.applicationContext
        if (!isEnabled(app)) return
        val body = text.trim()
        if (body.isEmpty()) return
        val reason = SensitivityGuard.reasonFor(text = body, title = "", packageName = null, category = null)
        if (reason != null) {
            val msg = "Blocked sensitive clipboard content ($reason)"
            AutomationLog.log(app, msg)
            _status.value = msg
            return
        }
        _latest.value = CapturedItem(
            sourcePackage = "clipboard",
            sourceLabel = "Clipboard",
            text = body.take(MAX_TEXT),
            fromNotification = false
        )
        _status.value = "Captured clipboard text · quick actions ready"
        AutomationLog.log(app, "Captured clipboard text · quick actions ready")
    }
}

/** Quick actions offered for captured notification or clipboard text. */
enum class QuickAction(val id: String, val label: String) {
    SUMMARIZE("summarize", "Summarize"),
    TRANSLATE("translate", "Translate"),
    DRAFT_REPLY("reply", "Draft reply"),
    LINK_CHECK("link", "Link check")
}

object QuickActions {
    private const val SUMMARY_SYSTEM =
        "You summarize notifications and copied text. Reply with 1 to 2 short plain sentences. " +
            "No markdown, no emotion tags, no quotes."
    private const val TRANSLATE_SYSTEM =
        "You translate short notifications and copied text. If the text is not English, translate it " +
            "into clear English. If it is already English, translate it into simple Bangla. " +
            "Keep names and numbers. Reply with only the translation, no markdown."
    private const val REPLY_SYSTEM =
        "You draft one short, polite reply to a message or notification. Reply with only the reply text. " +
            "No markdown, no emotion tags, no quotes."

    private val urlRegex = Regex("https?://[^\\s<>\"')]+", RegexOption.IGNORE_CASE)

    /**
     * Runs one quick action. Sensitive text is always blocked here too, even if a
     * caller passes it directly, so no auto-action can run on OTP/password/banking content.
     */
    suspend fun run(context: Context, action: QuickAction, rawText: String, llm: LlmEngine?): String {
        val app = context.applicationContext
        val reason = SensitivityGuard.reasonFor(text = rawText)
        if (reason != null) {
            val msg = "Blocked: sensitive content ($reason). Quick actions never run on OTPs, passwords or banking/payment content."
            AutomationLog.log(app, msg)
            NotificationIntel.setStatus(msg)
            return msg
        }
        val text = rawText.trim().take(4000)
        if (text.isEmpty()) return "No text to work on."

        val result = when (action) {
            QuickAction.SUMMARIZE -> {
                val ai = llm?.complete(SUMMARY_SYSTEM, text, 220)
                ai?.takeIf { it.isNotBlank() } ?: localSummary(text)
            }
            QuickAction.TRANSLATE -> {
                llm?.complete(TRANSLATE_SYSTEM, text, 420)?.takeIf { it.isNotBlank() }
                    ?: "Translation needs an AI key (or the request failed). Add a Gemini, OpenRouter or Groq key in Settings → LLM."
            }
            QuickAction.DRAFT_REPLY -> {
                llm?.complete(REPLY_SYSTEM, text, 220)?.takeIf { it.isNotBlank() }
                    ?: "Draft reply needs an AI key (or the request failed). Add a Gemini, OpenRouter or Groq key in Settings → LLM."
            }
            QuickAction.LINK_CHECK -> checkLinks(text)
        }
        val msg = "${action.label}: $result"
        AutomationLog.log(app, "Quick action ${action.label} finished")
        NotificationIntel.setStatus(msg.take(500))
        return result
    }

    private fun localSummary(text: String): String {
        val sentences = text.split(Regex("(?<=[.!?।])\\s+|\\n+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val picked = sentences.take(2).joinToString(" ")
        val out = if (picked.isBlank()) text else picked
        return "(Local summary, no AI key) " + out.take(260)
    }

    private fun checkLinks(text: String): String {
        val urls = urlRegex.findAll(text)
            .map { it.value.trimEnd('.', ',', ';', ':', '!', '?', '।') }
            .distinct()
            .toList()
        if (urls.isEmpty()) return "No links found in this text."
        val shorteners = setOf(
            "bit.ly", "tinyurl.com", "t.co", "goo.gl", "cutt.ly", "rb.gy", "is.gd",
            "shorturl.at", "t.ly", "ow.ly", "buff.ly", "rebrand.ly"
        )
        val riskyWords = listOf(
            "login", "signin", "verify", "secure", "update", "account", "password",
            "free", "prize", "gift", "bonus", "wallet", "bank", "claim", "win", "urgent", "otp"
        )
        val out = StringBuilder()
        urls.forEach { url ->
            val uri = runCatching { Uri.parse(url) }.getOrNull()
            val scheme = uri?.scheme?.lowercase().orEmpty()
            val host = uri?.host?.lowercase().orEmpty().ifBlank { "unknown host" }
            val flags = ArrayList<String>()
            if (scheme != "https") flags.add("not HTTPS")
            if (host in shorteners) flags.add("shortened link")
            if (Regex("^\\d{1,3}(\\.\\d{1,3}){3}$").matches(host)) flags.add("raw IP address")
            if (host.contains("xn--")) flags.add("encoded domain")
            val lowerUrl = url.lowercase()
            val words = riskyWords.filter { lowerUrl.contains(it) }
            if (words.isNotEmpty()) flags.add("risky words: " + words.joinToString(", "))
            val verdict = if (flags.isEmpty()) "no pattern flags; still verify the sender" else flags.joinToString(" · ")
            out.append(url).append("\nHost: ").append(host).append(" · ").append(verdict).append("\n")
        }
        out.append("Offline pattern check only. Do not open links from unknown senders.")
        return out.toString().trim()
    }
}
