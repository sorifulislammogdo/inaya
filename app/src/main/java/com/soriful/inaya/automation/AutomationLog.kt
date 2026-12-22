// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya.automation

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Shared prefs used by automation, screen awareness and scheduled tasks. */
object AutomationPrefs {
    const val FILE = "inaya_automation"
    const val KEY_DRY_RUN = "dry_run"
    const val KEY_KILL_SWITCH = "kill_switch"
    const val KEY_LAST_CAPTURE = "last_capture"
    const val KEY_LAST_CAPTURE_PATH = "last_capture_path"
    const val KEY_LAST_CAPTURE_AT = "last_capture_at"
    const val KEY_LAST_CAPTURE_TEXT = "last_capture_text"

    fun get(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
}

/** Small rolling status log shown in the Automation screen. */
object AutomationLog {
    private val _lines = MutableStateFlow<List<String>>(emptyList())
    val lines: StateFlow<List<String>> = _lines.asStateFlow()

    private fun stamp(): String = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())

    fun log(context: Context, message: String) {
        val line = "${stamp()} · $message"
        val updated = (_lines.value + line).takeLast(60)
        _lines.value = updated
        runCatching {
            AutomationPrefs.get(context).edit().putString("log", updated.joinToString("\n")).apply()
        }
    }

    fun load(context: Context) {
        val stored = runCatching { AutomationPrefs.get(context).getString("log", "") }.getOrNull().orEmpty()
        _lines.value = stored.lines().filter { it.isNotBlank() }.takeLast(60)
    }

    fun clear(context: Context) {
        _lines.value = emptyList()
        runCatching { AutomationPrefs.get(context).edit().remove("log").apply() }
    }
}
