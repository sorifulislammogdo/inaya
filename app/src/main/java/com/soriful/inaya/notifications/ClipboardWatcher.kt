// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya.notifications

import android.content.ClipboardManager
import android.content.Context

/**
 * Watches clipboard changes only while an Inaya activity is in front.
 * Android 10+ only lets the foreground app read the clipboard, so this is
 * opt-in through NotificationIntel.enabled and never runs in the background.
 */
class ClipboardWatcher(private val context: Context) : ClipboardManager.OnPrimaryClipChangedListener {
    private val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager

    fun start() {
        runCatching { manager?.addPrimaryClipChangedListener(this) }
    }

    fun stop() {
        runCatching { manager?.removePrimaryClipChangedListener(this) }
    }

    override fun onPrimaryClipChanged() {
        if (!NotificationIntel.isEnabled(context)) return
        readNow()
    }

    /** Reads the current clipboard text and sends it to NotificationIntel. Returns null if empty or unreadable. */
    fun readNow(): String? {
        val clip = runCatching { manager?.primaryClip }.getOrNull() ?: return null
        if (clip.itemCount <= 0) return null
        val text = runCatching { clip.getItemAt(0).coerceToText(context)?.toString() }
            .getOrNull()
            ?.trim()
            .orEmpty()
        if (text.isEmpty()) return null
        NotificationIntel.onClipboard(context, text)
        return text
    }
}
