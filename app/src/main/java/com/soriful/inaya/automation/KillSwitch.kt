// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya.automation

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.soriful.inaya.screen.ScreenCaptureService

/**
 * Global automation kill switch.
 * While engaged, every action and scheduled task is skipped. It is engaged from
 * the Automation screen or by pressing Volume Down three times quickly while
 * the accessibility service is on.
 */
object KillSwitch {
    fun isEngaged(context: Context): Boolean =
        runCatching { AutomationPrefs.get(context).getBoolean(AutomationPrefs.KEY_KILL_SWITCH, false) }.getOrDefault(false)

    fun engage(context: Context) {
        val app = context.applicationContext
        AutomationPrefs.get(app).edit().putBoolean(AutomationPrefs.KEY_KILL_SWITCH, true).apply()
        runCatching { ScreenCaptureService.stop(app) }
        AutomationLog.log(app, "Kill switch ON: screen capture stopped and automation blocked")
        AutomationNotifications.notifyKill(app)
    }

    fun disengage(context: Context) {
        val app = context.applicationContext
        AutomationPrefs.get(app).edit().putBoolean(AutomationPrefs.KEY_KILL_SWITCH, false).apply()
        AutomationLog.log(app, "Kill switch off: automation can run again")
    }
}

/** Notification action receiver for stopping automation from a task notification. */
class KillSwitchReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == ACTION_STOP) {
            KillSwitch.engage(context.applicationContext)
        }
    }

    companion object {
        const val ACTION_STOP = "com.soriful.inaya.action.KILL_AUTOMATION"
    }
}
