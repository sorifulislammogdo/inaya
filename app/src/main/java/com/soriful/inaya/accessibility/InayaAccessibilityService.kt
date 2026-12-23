// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.soriful.inaya.automation.AutomationLog
import com.soriful.inaya.automation.KillSwitch
import com.soriful.inaya.profiles.ForegroundAppTracker

/**
 * Accessibility service that runs bounded UI actions (tap, scroll, back, text
 * input, app launch) and can read visible screen text for screen awareness.
 * A triple Volume Down press engages the global kill switch.
 */
class InayaAccessibilityService : AccessibilityService() {

    private var volumeDownCount = 0
    private var lastVolumeDownAt = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        AutomationLog.log(this, "Accessibility service connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Foreground app detection for app-aware profiles (only while this service is on).
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName?.toString()
            if (!pkg.isNullOrBlank()) ForegroundAppTracker.update(this, pkg)
        }
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        if (instance === this) instance = null
        ForegroundAppTracker.clear()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        ForegroundAppTracker.clear()
        super.onDestroy()
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN && event.action == KeyEvent.ACTION_DOWN) {
            val now = SystemClock.elapsedRealtime()
            if (now - lastVolumeDownAt <= 1500L) volumeDownCount++ else volumeDownCount = 1
            lastVolumeDownAt = now
            if (volumeDownCount >= 3) {
                volumeDownCount = 0
                KillSwitch.engage(this)
                return true
            }
        }
        return super.onKeyEvent(event)
    }

    /** Reads visible text and content descriptions from the active window, bounded by size. */
    fun readScreenText(): String {
        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return ""
        val out = ArrayList<String>()
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.addLast(root)
        var visited = 0
        while (stack.isNotEmpty() && visited < 120 && out.joinToString(" ").length < 4000) {
            val node = stack.removeLast()
            visited++
            val text = node.text?.toString()?.trim().orEmpty()
            val desc = node.contentDescription?.toString()?.trim().orEmpty()
            if (text.isNotEmpty()) out.add(text)
            if (desc.isNotEmpty() && desc != text) out.add(desc)
            for (i in 0 until node.childCount) {
                val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
                stack.addLast(child)
            }
        }
        return out.joinToString(" · ").take(4000)
    }

    companion object {
        @Volatile
        var instance: InayaAccessibilityService? = null
            private set

        /** True when the user has enabled Inaya in Android Accessibility settings. */
        fun isEnabled(context: Context): Boolean {
            val expected = ComponentName(context, InayaAccessibilityService::class.java)
            val enabled = runCatching {
                Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            }.getOrNull() ?: return false
            return enabled.split(':').any { part ->
                ComponentName.unflattenFromString(part.trim()) == expected
            }
        }
    }
}
