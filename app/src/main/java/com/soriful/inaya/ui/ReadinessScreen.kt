// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.soriful.inaya.accessibility.InayaAccessibilityService
import com.soriful.inaya.automation.AutomationLog
import com.soriful.inaya.screen.ScreenCaptureState
import com.soriful.inaya.ui.theme.InayaBg
import com.soriful.inaya.ui.theme.InayaError
import com.soriful.inaya.ui.theme.InayaOnSurface
import com.soriful.inaya.ui.theme.InayaOnSurfaceDim
import com.soriful.inaya.ui.theme.InayaSage
import com.soriful.inaya.ui.theme.InayaSurface

private data class ReadinessStatus(
    val accessibility: Boolean,
    val captureActive: Boolean,
    val overlay: Boolean,
    val batteryIgnoring: Boolean,
    val notifications: Boolean
)

private fun readStatus(context: Context): ReadinessStatus {
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    val notifications = runCatching { NotificationManagerCompat.from(context).areNotificationsEnabled() }.getOrDefault(false)
    return ReadinessStatus(
        accessibility = InayaAccessibilityService.isEnabled(context),
        captureActive = ScreenCaptureState.active.value,
        overlay = runCatching { Settings.canDrawOverlays(context) }.getOrDefault(false),
        batteryIgnoring = runCatching { pm?.isIgnoringBatteryOptimizations(context.packageName) == true }.getOrDefault(false),
        notifications = notifications
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadinessRoute(onBack: () -> Unit) {
    val context = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val status = remember(refresh) { readStatus(context) }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        AutomationLog.log(context, if (granted) "Notification permission granted" else "Notification permission denied")
        refresh++
    }

    fun openSettings(intent: Intent, label: String) {
        runCatching {
            context.startActivity(intent)
        }.onFailure { AutomationLog.log(context, "Could not open $label settings: ${it.message}") }
    }

    Scaffold(
        containerColor = InayaBg,
        topBar = {
            TopAppBar(
                title = { Text("Permission & OEM readiness") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = InayaBg,
                    titleContentColor = InayaOnSurface,
                    navigationIconContentColor = InayaOnSurface
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ReadinessCard(
                title = "Accessibility service",
                ok = status.accessibility,
                okText = "Enabled",
                badText = "Off. Needed for tap, scroll, back, text input and app launch.",
                buttonText = "Open Accessibility settings",
                onClick = { openSettings(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS), "Accessibility") }
            )

            ReadinessCard(
                title = "Screen capture (MediaProjection)",
                ok = status.captureActive,
                okText = "Capturing now (indicator and Stop are visible)",
                badText = "Not capturing. Consent is requested each time from the Automation screen.",
                buttonText = null,
                onClick = {}
            )

            ReadinessCard(
                title = "Display over other apps (floating indicator)",
                ok = status.overlay,
                okText = "Granted",
                badText = "Not granted. Capture works with the notification Stop only.",
                buttonText = "Open Overlay settings",
                onClick = {
                    openSettings(
                        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")),
                        "Overlay"
                    )
                }
            )

            ReadinessCard(
                title = "Battery optimization",
                ok = status.batteryIgnoring,
                okText = "Ignoring battery optimization (tasks can wake more reliably)",
                badText = "Optimized. OEM battery savers may delay alarms or block background app launch.",
                buttonText = "Allow background",
                onClick = {
                    val direct = Intent(
                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:${context.packageName}")
                    )
                    runCatching { context.startActivity(direct) }.onFailure {
                        openSettings(
                            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
                            "battery optimization"
                        )
                    }
                }
            )

            ReadinessCard(
                title = "Notifications",
                ok = status.notifications,
                okText = "Allowed",
                badText = "Blocked. Task alerts and the capture Stop notification need this permission.",
                buttonText = "Allow notifications",
                onClick = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !status.notifications) {
                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        openSettings(
                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                            "notification"
                        )
                    }
                }
            )

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = InayaSurface,
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.07f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("OEM notes", color = InayaOnSurface, fontWeight = FontWeight.Medium)
                    Text(
                        "Device: ${Build.MANUFACTURER} ${Build.MODEL}\n" +
                            "If tasks do not fire, the app does not open in the background, or screen capture stops early: " +
                            "enable Autostart / background activity for Inaya, allow 'Display over other apps', " +
                            "allow notifications, and turn off battery optimization. Some OEMs block background app launch " +
                            "even with these permissions; Inaya then logs a clear status and shows a notification instead.",
                        color = InayaOnSurfaceDim,
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedButton(
                        onClick = { refresh++ },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp)
                    ) { Text("Refresh status", fontSize = 13.sp) }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ReadinessCard(
    title: String,
    ok: Boolean,
    okText: String,
    badText: String,
    buttonText: String?,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = InayaSurface,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.07f))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (ok) "✓" else "✕",
                    color = if (ok) InayaSage else InayaError,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.padding(horizontal = 3.dp))
                Text(title, color = InayaOnSurface, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            }
            Text(
                text = if (ok) okText else badText,
                color = if (ok) InayaOnSurfaceDim else InayaError,
                style = MaterialTheme.typography.bodySmall
            )
            if (buttonText != null) {
                OutlinedButton(onClick = onClick, shape = RoundedCornerShape(14.dp)) {
                    Text(buttonText, fontSize = 12.sp)
                }
            }
        }
    }
}
