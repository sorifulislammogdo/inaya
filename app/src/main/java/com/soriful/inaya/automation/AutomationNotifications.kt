// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya.automation

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.soriful.inaya.MainActivity
import com.soriful.inaya.R
import com.soriful.inaya.tasks.ScheduledTask

object AutomationNotifications {
    const val CHANNEL_SCREEN = "inaya_screen_capture"
    const val CHANNEL_TASKS = "inaya_scheduled_tasks"
    const val CHANNEL_KILL = "inaya_kill_switch"

    const val ID_SCREEN = 4101
    const val ID_KILL = 4102
    const val ID_TASK = 4110

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_SCREEN, "Screen capture", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Shown while Inaya is capturing the screen"
                    setShowBadge(false)
                }
            )
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_TASKS, "Scheduled tasks", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Alerts when a scheduled Inaya task triggers"
                }
            )
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_KILL, "Automation kill switch", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Shown when automation is stopped by the kill switch"
                }
            )
        }
    }

    private fun openAppIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun screenNotification(context: Context): android.app.Notification {
        ensureChannels(context)
        val stop = android.app.PendingIntent.getService(
            context,
            1,
            Intent(context, com.soriful.inaya.screen.ScreenCaptureService::class.java).setAction(com.soriful.inaya.screen.ScreenCaptureService.ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(context, CHANNEL_SCREEN)
            .setSmallIcon(R.drawable.ic_inaya_logo)
            .setContentTitle("Inaya is capturing the screen")
            .setContentText("Tap Stop to end capture. A floating indicator is shown while active.")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent(context))
            .addAction(0, "Stop capture", stop)
            .build()
    }

    fun notifyKill(context: Context) {
        ensureChannels(context)
        val notif = NotificationCompat.Builder(context, CHANNEL_KILL)
            .setSmallIcon(R.drawable.ic_inaya_logo)
            .setContentTitle("Automation stopped")
            .setContentText("The kill switch is on. Open Inaya to reset it.")
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(context))
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(ID_KILL, notif) }
    }

    fun notifyTask(context: Context, task: ScheduledTask) {
        ensureChannels(context)
        val stop = PendingIntent.getBroadcast(
            context,
            2,
            Intent(context, KillSwitchReceiver::class.java).setAction(KillSwitchReceiver.ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(context, CHANNEL_TASKS)
            .setSmallIcon(R.drawable.ic_inaya_logo)
            .setContentTitle("Inaya task")
            .setContentText(task.goal.take(180))
            .setStyle(NotificationCompat.BigTextStyle().bigText(task.goal))
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(context))
            .addAction(0, "Stop automation", stop)
            .build()
        val id = ID_TASK + (task.id.hashCode() and 0x0FFF)
        runCatching { NotificationManagerCompat.from(context).notify(id, notif) }
    }
}
