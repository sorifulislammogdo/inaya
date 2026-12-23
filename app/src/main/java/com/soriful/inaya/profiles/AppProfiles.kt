// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya.profiles

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** Context profile chosen from the foreground app. DEFAULT is always the safe fallback. */
enum class ContextProfile(
    val id: String,
    val label: String,
    val description: String,
    val promptHint: String,
    val proactiveSuppressed: Boolean
) {
    DEFAULT(
        id = "default",
        label = "Default",
        description = "Normal chat. Proactive check-ins follow the Settings timer and guards.",
        promptHint = "",
        proactiveSuppressed = false
    ),
    BROWSER_DOCS(
        id = "browser_docs",
        label = "Browser / Docs",
        description = "Summary and translation bias when reading pages or documents.",
        promptHint = "The user is reading in a browser or document app. Prefer concise summaries, key points and translation help. When they ask about text, a page or a document, summarize or translate it clearly.",
        proactiveSuppressed = false
    ),
    MEDIA_CHAT(
        id = "media_chat",
        label = "Media / Chat",
        description = "Suppresses proactive check-ins while media or chat apps are in front.",
        promptHint = "The user is in a media or chat app. Keep replies short and practical.",
        proactiveSuppressed = true
    );

    companion object {
        fun fromId(id: String?): ContextProfile = entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

/** One per-app rule: toggle and profile choice for a package. */
data class AppRule(
    val packageName: String,
    val label: String,
    val profileId: String,
    val enabled: Boolean
)

/**
 * Stores the global app-aware toggle, the safe default profile and per-app rules.
 * Detection itself comes from the opt-in accessibility service.
 */
class AppProfiles(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val _enabled = MutableStateFlow(prefs.getBoolean("enabled", true))
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _defaultProfileId = MutableStateFlow(ContextProfile.fromId(prefs.getString("default_profile", null)).id)
    val defaultProfileId: StateFlow<String> = _defaultProfileId.asStateFlow()

    private val _rules = MutableStateFlow(loadRules())
    val rules: StateFlow<List<AppRule>> = _rules.asStateFlow()

    fun setEnabled(value: Boolean) {
        _enabled.value = value
        prefs.edit().putBoolean("enabled", value).apply()
    }

    fun setDefaultProfile(profileId: String) {
        val clean = ContextProfile.fromId(profileId).id
        _defaultProfileId.value = clean
        prefs.edit().putString("default_profile", clean).apply()
    }

    fun addOrUpdateRule(packageName: String, label: String, profileId: String) {
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return
        val rule = AppRule(
            packageName = pkg,
            label = label.trim().ifBlank { pkg },
            profileId = ContextProfile.fromId(profileId).id,
            enabled = true
        )
        val updated = _rules.value.filterNot { it.packageName.equals(pkg, ignoreCase = true) } + rule
        _rules.value = updated
        saveRules(updated)
    }

    fun setRuleEnabled(packageName: String, enabled: Boolean) {
        val updated = _rules.value.map {
            if (it.packageName.equals(packageName, ignoreCase = true)) it.copy(enabled = enabled) else it
        }
        _rules.value = updated
        saveRules(updated)
    }

    fun removeRule(packageName: String) {
        val updated = _rules.value.filterNot { it.packageName.equals(packageName, ignoreCase = true) }
        _rules.value = updated
        saveRules(updated)
    }

    /** Safe resolution: master off -> DEFAULT; enabled rule -> its profile; otherwise the default profile. */
    fun resolve(packageName: String?): ContextProfile {
        if (!_enabled.value) return ContextProfile.DEFAULT
        if (!packageName.isNullOrBlank()) {
            val rule = _rules.value.firstOrNull {
                it.packageName.equals(packageName, ignoreCase = true) && it.enabled
            }
            if (rule != null) return ContextProfile.fromId(rule.profileId)
        }
        return ContextProfile.fromId(_defaultProfileId.value)
    }

    private fun loadRules(): List<AppRule> {
        val raw = runCatching { prefs.getString("rules", "[]") }.getOrNull() ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val pkg = o.optString("package").trim()
                if (pkg.isEmpty()) null else AppRule(
                    packageName = pkg,
                    label = o.optString("label").ifBlank { pkg },
                    profileId = ContextProfile.fromId(o.optString("profile")).id,
                    enabled = o.optBoolean("enabled", true)
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun saveRules(rules: List<AppRule>) {
        val arr = JSONArray()
        rules.forEach { rule ->
            arr.put(
                JSONObject()
                    .put("package", rule.packageName)
                    .put("label", rule.label)
                    .put("profile", rule.profileId)
                    .put("enabled", rule.enabled)
            )
        }
        prefs.edit().putString("rules", arr.toString()).apply()
    }

    companion object {
        private const val PREFS = "inaya_app_profiles"
    }
}

/**
 * Tracks the foreground app reported by the opt-in accessibility service.
 * Null means no app detected yet (permission off or not reported).
 */
object ForegroundAppTracker {
    private val ignored = setOf(
        "com.android.systemui",
        "com.android.phone",
        "android",
        "com.android.providers.settings"
    )

    private val _foregroundPackage = MutableStateFlow<String?>(null)
    val foregroundPackage: StateFlow<String?> = _foregroundPackage.asStateFlow()

    fun update(context: Context, packageName: String?) {
        val pkg = packageName?.trim().orEmpty()
        if (pkg.isEmpty()) return
        if (pkg == context.packageName) {
            // Inaya itself is in front: no other app is active, so use the safe default profile.
            _foregroundPackage.value = null
            return
        }
        if (pkg in ignored) return
        if (pkg.contains("inputmethod", ignoreCase = true) || pkg.contains("honeyboard", ignoreCase = true)) return
        _foregroundPackage.value = pkg
    }

    fun clear() {
        _foregroundPackage.value = null
    }
}
