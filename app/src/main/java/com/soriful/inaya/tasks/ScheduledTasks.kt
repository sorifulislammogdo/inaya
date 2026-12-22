// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya.tasks

import android.app.AlarmManager
import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.soriful.inaya.accessibility.InayaAccessibilityService
import com.soriful.inaya.automation.AccessibilityActionEngine
import com.soriful.inaya.automation.AutomationLog
import com.soriful.inaya.automation.AutomationNotifications
import com.soriful.inaya.automation.AutomationPrefs
import com.soriful.inaya.automation.KillSwitch
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/** One saved scheduled task. */
data class ScheduledTask(
    val id: String,
    val goal: String,
    val triggerAtMillis: Long,
    val targetAppPackage: String = "",
    val repeatDaily: Boolean = false
)

/** Stores tasks in SharedPreferences and schedules them with AlarmManager. */
object TaskRepository {
    private const val KEY_TASKS = "scheduled_tasks"
    private const val DAY_MS = 24L * 60L * 60L * 1000L

    fun load(context: Context): List<ScheduledTask> {
        val raw = runCatching { AutomationPrefs.get(context).getString(KEY_TASKS, "[]") }.getOrNull() ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optString("id")
                val goal = o.optString("goal")
                val at = o.optLong("trigger_at", 0L)
                if (id.isBlank() || goal.isBlank() || at <= 0L) null else ScheduledTask(
                    id = id,
                    goal = goal,
                    triggerAtMillis = at,
                    targetAppPackage = o.optString("target_app"),
                    repeatDaily = o.optBoolean("repeat_daily", false)
                )
            }
        }.getOrDefault(emptyList())
    }

    fun save(context: Context, tasks: List<ScheduledTask>) {
        val arr = JSONArray()
        tasks.forEach { t ->
            arr.put(
                JSONObject()
                    .put("id", t.id)
                    .put("goal", t.goal)
                    .put("trigger_at", t.triggerAtMillis)
                    .put("target_app", t.targetAppPackage)
                    .put("repeat_daily", t.repeatDaily)
            )
        }
        AutomationPrefs.get(context).edit().putString(KEY_TASKS, arr.toString()).apply()
    }

    fun add(context: Context, task: ScheduledTask) {
        save(context, load(context) + task)
        schedule(context, task)
        AutomationLog.log(context, "Task saved for ${formatTime(task.triggerAtMillis)}: ${task.goal.take(80)}")
    }

    fun remove(context: Context, id: String) {
        cancelAlarm(context, id)
        save(context, load(context).filter { it.id != id })
        AutomationLog.log(context, "Task removed")
    }

    private fun pendingIntent(context: Context, id: String): PendingIntent {
        val intent = Intent(context, TaskAlarmReceiver::class.java).apply {
            putExtra("task_id", id)
        }
        return PendingIntent.getBroadcast(
            context,
            id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun schedule(context: Context, task: ScheduledTask) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = pendingIntent(context, task.id)
        runCatching {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, task.triggerAtMillis, pi)
        }.onFailure {
            AutomationLog.log(context, "Could not schedule task alarm: ${it.message ?: it.javaClass.simpleName}")
        }
    }

    fun cancelAlarm(context: Context, id: String) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        runCatching { am.cancel(pendingIntent(context, id)) }
    }

    /** Next local time for hour:minute today, or tomorrow if that time has passed. */
    fun nextTrigger(hour: Int, minute: Int): Long {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= System.currentTimeMillis()) cal.add(Calendar.DAY_OF_YEAR, 1)
        return cal.timeInMillis
    }

    fun rescheduleAll(context: Context) {
        val now = System.currentTimeMillis()
        val updated = ArrayList<ScheduledTask>()
        load(context).forEach { task ->
            if (task.triggerAtMillis > now) {
                schedule(context, task)
                updated.add(task)
            } else if (task.repeatDaily) {
                var t = task.triggerAtMillis
                while (t <= now) t += DAY_MS
                val next = task.copy(triggerAtMillis = t)
                schedule(context, next)
                updated.add(next)
            } else {
                AutomationLog.log(context, "Missed one-time task while device was off: ${task.goal.take(80)}")
            }
        }
        save(context, updated)
    }

    fun formatTime(millis: Long): String = java.text.SimpleDateFormat("d MMM, HH:mm", java.util.Locale.US)
        .format(java.util.Date(millis))

    internal const val DAY_MS_INTERNAL = DAY_MS
}

/** Alarm receiver: never crashes. Logs a clear status when the device is locked or blocked. */
class TaskAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val id = intent.getStringExtra("task_id") ?: return
        val task = TaskRepository.load(app).firstOrNull { it.id == id } ?: return
        val now = System.currentTimeMillis()
        AutomationNotifications.ensureChannels(app)
        AutomationLog.log(app, "Task triggered: ${task.goal.take(100)}")
        runCatching {
            val locked = (app.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager)?.isDeviceLocked == true
            when {
                KillSwitch.isEngaged(app) ->
                    AutomationLog.log(app, "Task skipped: kill switch is on")
                locked ->
                    AutomationLog.log(app, "Task skipped action: device is locked. Notification shown instead.")
                task.targetAppPackage.isNotBlank() && !InayaAccessibilityService.isEnabled(app) ->
                    AutomationLog.log(app, "Task skipped app launch: Accessibility service is off. Notification shown instead.")
                task.targetAppPackage.isNotBlank() -> {
                    val result = AccessibilityActionEngine.openApp(app, task.targetAppPackage)
                    AutomationLog.log(app, "Task action: ${result.message}")
                }
                else ->
                    AutomationLog.log(app, "Task has no target app: notification shown")
            }
            AutomationNotifications.notifyTask(app, task)
        }.onFailure {
            AutomationLog.log(app, "Task error: ${it.message ?: it.javaClass.simpleName}")
        }
        runCatching {
            val all = TaskRepository.load(app)
            if (task.repeatDaily) {
                var nextAt = task.triggerAtMillis + TaskRepository.DAY_MS_INTERNAL
                while (nextAt <= now) nextAt += TaskRepository.DAY_MS_INTERNAL
                val next = task.copy(triggerAtMillis = nextAt)
                TaskRepository.save(app, all.map { if (it.id == id) next else it })
                TaskRepository.schedule(app, next)
                AutomationLog.log(app, "Daily task rescheduled for ${TaskRepository.formatTime(nextAt)}")
            } else {
                TaskRepository.save(app, all.filter { it.id != id })
            }
        }.onFailure {
            AutomationLog.log(app, "Could not reschedule task: ${it.message ?: it.javaClass.simpleName}")
        }
    }
}

/** Re-schedules tasks after reboot. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        runCatching {
            AutomationNotifications.ensureChannels(context)
            TaskRepository.rescheduleAll(context)
            AutomationLog.log(context, "Scheduled tasks restored after reboot")
        }
    }
}
