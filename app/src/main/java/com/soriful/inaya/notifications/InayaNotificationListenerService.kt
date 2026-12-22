// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya.notifications

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.soriful.inaya.automation.AutomationLog

/**
 * Opt-in notification listener. It only runs after the user grants notification access,
 * and it hands posted notifications to NotificationIntel, which blocks sensitive content
 * and sources that are not allowed before any text is kept.
 */
class InayaNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        NotificationIntel.sync(this)
        AutomationLog.log(this, "Notification access connected")
    }

    override fun onListenerDisconnected() {
        AutomationLog.log(this, "Notification access disconnected")
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val sb = sbn ?: return
        val pkg = sb.packageName ?: return
        if (pkg == applicationContext.packageName) return
        val notif = sb.notification ?: return
        val extras = notif.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
            .ifBlank { extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty() }
            .ifBlank { extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty() }
        if (title.isBlank() && text.isBlank()) return
        val category = notif.category
        NotificationIntel.onNotification(this, pkg, title, text, category)
    }
}
