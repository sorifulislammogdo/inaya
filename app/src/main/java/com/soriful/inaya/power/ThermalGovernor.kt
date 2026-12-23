// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya.power

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.soriful.inaya.automation.AutomationLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Current power/heat state and the automatic throttles it applies. */
data class GovernorState(
    val throttled: Boolean = false,
    val reason: String = "",
    val batteryPercent: Int = -1,
    val charging: Boolean = false,
    val temperatureC: Float = 0f,
    val thermalStatus: Int = 0,
    val avatarFps: Int = ThermalGovernor.NORMAL_FPS,
    val checkInsAllowed: Boolean = true,
    val captureCooldownMs: Long = 0L
) {
    val statusLabel: String get() = if (throttled) "Throttled ($reason)" else "Normal"

    val thermalLabel: String
        get() = when (thermalStatus) {
            PowerManager.THERMAL_STATUS_NONE -> "none"
            PowerManager.THERMAL_STATUS_LIGHT -> "light"
            PowerManager.THERMAL_STATUS_MODERATE -> "moderate"
            PowerManager.THERMAL_STATUS_SEVERE -> "severe"
            PowerManager.THERMAL_STATUS_CRITICAL -> "critical"
            PowerManager.THERMAL_STATUS_EMERGENCY -> "emergency"
            PowerManager.THERMAL_STATUS_SHUTDOWN -> "shutdown"
            else -> "unknown"
        }
}

/**
 * Watches battery level, charging state, battery temperature and Android thermal status.
 * On low battery (<= 15% and not charging) or high heat (>= 40 C or thermal status moderate
 * or worse) it lowers avatar FPS, pauses background check-ins and slows screen capture.
 */
object ThermalGovernor {
    const val NORMAL_FPS = 34
    const val THROTTLED_FPS = 16
    const val LOW_BATTERY_PERCENT = 15
    const val HIGH_TEMPERATURE_C = 40f
    const val THROTTLED_CAPTURE_COOLDOWN_MS = 5000L

    private val _state = MutableStateFlow(GovernorState())
    val state: StateFlow<GovernorState> = _state.asStateFlow()

    @Volatile
    private var appContext: Context? = null
    private var receiver: BroadcastReceiver? = null
    private var thermalListener: Any? = null
    private val handler = Handler(Looper.getMainLooper())
    private var pollTask: Runnable? = null
    private var lastThrottled = false

    fun init(context: Context) {
        val app = context.applicationContext
        if (appContext != null) {
            refresh()
            return
        }
        appContext = app
        runCatching {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_BATTERY_CHANGED)
                addAction(Intent.ACTION_BATTERY_LOW)
                addAction(Intent.ACTION_BATTERY_OKAY)
                addAction(Intent.ACTION_POWER_CONNECTED)
                addAction(Intent.ACTION_POWER_DISCONNECTED)
            }
            val r = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    refresh()
                }
            }
            receiver = r
            ContextCompat.registerReceiver(app, r, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                val pm = app.getSystemService(Context.POWER_SERVICE) as PowerManager
                val listener = PowerManager.OnThermalStatusChangedListener { refresh() }
                pm.addThermalStatusListener(app.mainExecutor, listener)
                thermalListener = listener
            }
        }
        refresh()
        val task = object : Runnable {
            override fun run() {
                refresh()
                handler.postDelayed(this, 20_000L)
            }
        }
        pollTask = task
        handler.postDelayed(task, 20_000L)
    }

    fun refresh() {
        val app = appContext ?: return
        runCatching {
            val batteryIntent = app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            val percent = if (level >= 0 && scale > 0) (level * 100 / scale).coerceIn(0, 100) else -1
            val plugged = batteryIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
            val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val charging = plugged != 0 ||
                status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
                ?: Int.MIN_VALUE
            val tempC = if (tempTenths != Int.MIN_VALUE) tempTenths / 10f else 0f
            val pm = app.getSystemService(Context.POWER_SERVICE) as? PowerManager
            val thermalStatus = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                runCatching { pm?.currentThermalStatus ?: 0 }.getOrDefault(0)
            } else 0

            val lowBattery = percent in 0..LOW_BATTERY_PERCENT && !charging
            val hotTemp = tempC > 0f && tempC >= HIGH_TEMPERATURE_C
            val hotThermal = thermalStatus >= PowerManager.THERMAL_STATUS_MODERATE
            val reasons = ArrayList<String>()
            if (lowBattery) reasons.add("battery $percent%")
            if (hotTemp) reasons.add("battery ${"%.1f".format(tempC)}°C")
            if (hotThermal) reasons.add("thermal $thermalStatus")
            val throttled = reasons.isNotEmpty()
            val newState = GovernorState(
                throttled = throttled,
                reason = reasons.joinToString(", "),
                batteryPercent = percent,
                charging = charging,
                temperatureC = tempC,
                thermalStatus = thermalStatus,
                avatarFps = if (throttled) THROTTLED_FPS else NORMAL_FPS,
                checkInsAllowed = !throttled,
                captureCooldownMs = if (throttled) THROTTLED_CAPTURE_COOLDOWN_MS else 0L
            )
            _state.value = newState
            if (throttled != lastThrottled) {
                lastThrottled = throttled
                val msg = if (throttled) {
                    "Thermal governor: throttled (${newState.reason}) · avatar ${newState.avatarFps} fps · check-ins off · capture cooldown ${newState.captureCooldownMs / 1000}s"
                } else {
                    "Thermal governor: normal · avatar ${newState.avatarFps} fps · check-ins allowed"
                }
                AutomationLog.log(app, msg)
            }
        }
    }
}
