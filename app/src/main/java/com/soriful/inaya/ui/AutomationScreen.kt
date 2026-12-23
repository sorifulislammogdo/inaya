// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.soriful.inaya.accessibility.InayaAccessibilityService
import com.soriful.inaya.automation.AccessibilityActionEngine
import com.soriful.inaya.automation.AutomationLog
import com.soriful.inaya.automation.KillSwitch
import com.soriful.inaya.InayaApp
import com.soriful.inaya.automation.TaskPlanner
import com.soriful.inaya.debug.FailureTimeline
import com.soriful.inaya.notifications.ClipboardWatcher
import com.soriful.inaya.notifications.NotificationIntel
import com.soriful.inaya.notifications.QuickAction
import com.soriful.inaya.notifications.QuickActions
import com.soriful.inaya.power.ThermalGovernor
import com.soriful.inaya.screen.ScreenCaptureService
import com.soriful.inaya.screen.ScreenCaptureState
import com.soriful.inaya.tasks.ScheduledTask
import com.soriful.inaya.tasks.TaskRepository
import com.soriful.inaya.ui.theme.InayaBg
import com.soriful.inaya.ui.theme.InayaError
import com.soriful.inaya.ui.theme.InayaOnSurface
import com.soriful.inaya.ui.theme.InayaOnSurfaceDim
import com.soriful.inaya.ui.theme.InayaPeach
import com.soriful.inaya.ui.theme.InayaPeachSoft
import com.soriful.inaya.ui.theme.InayaSage
import com.soriful.inaya.ui.theme.InayaSurface
import kotlinx.coroutines.launch
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutomationRoute(
    onBack: () -> Unit,
    onOpenReadiness: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val logLines by AutomationLog.lines.collectAsState()
    val captureActive by ScreenCaptureState.active.collectAsState()
    val intelEnabled by NotificationIntel.enabled.collectAsState()
    val intelSources by NotificationIntel.sources.collectAsState()
    val intelLatest by NotificationIntel.latest.collectAsState()
    val intelStatus by NotificationIntel.status.collectAsState()
    val failures by FailureTimeline.entries.collectAsState()
    val governor by ThermalGovernor.state.collectAsState()

    var killEngaged by remember { mutableStateOf(KillSwitch.isEngaged(context)) }
    var dryRun by remember { mutableStateOf(AccessibilityActionEngine.dryRunEnabled(context)) }
    var tasks by remember { mutableStateOf(TaskRepository.load(context)) }
    var lastCapture by remember { mutableStateOf(ScreenCaptureService.lastCaptureSummary(context)) }
    var command by remember { mutableStateOf("") }
    var pendingConfirm by remember { mutableStateOf<String?>(null) }
    var planRequest by remember { mutableStateOf("") }
    var currentPlan by remember { mutableStateOf<TaskPlanner.TaskPlan?>(null) }
    var showPlanConfirm by remember { mutableStateOf(false) }
    var planResults by remember { mutableStateOf<List<String>>(emptyList()) }
    var showAddTask by remember { mutableStateOf(false) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var listenerOn by remember { mutableStateOf(NotificationIntel.isListenerEnabled(context)) }
    var quickResult by remember { mutableStateOf<String?>(null) }
    var quickBusy by remember { mutableStateOf(false) }

    fun refresh() {
        killEngaged = KillSwitch.isEngaged(context)
        dryRun = AccessibilityActionEngine.dryRunEnabled(context)
        tasks = TaskRepository.load(context)
        lastCapture = ScreenCaptureService.lastCaptureSummary(context)
        NotificationIntel.sync(context)
        ThermalGovernor.refresh()
        listenerOn = NotificationIntel.isListenerEnabled(context)
        refreshTick++
    }

    LaunchedEffect(Unit) {
        AutomationLog.load(context)
        NotificationIntel.sync(context)
        ScreenCaptureState.active.value = ScreenCaptureState.active.value
    }
    LaunchedEffect(logLines.size) {
        lastCapture = ScreenCaptureService.lastCaptureSummary(context)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val projectionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            ScreenCaptureService.start(context, result.resultCode, data)
            AutomationLog.log(context, "Screen capture consent granted")
            refresh()
        } else {
            AutomationLog.log(context, "Screen capture consent cancelled")
        }
    }

    fun runPlan(plan: TaskPlanner.TaskPlan, confirmed: Boolean) {
        planResults = emptyList()
        scope.launch {
            val results = AccessibilityActionEngine.runSequence(context, plan.commands, confirmed)
            planResults = results.mapIndexed { i, r ->
                "${i + 1}. ${if (r.ok) "OK" else "BLOCKED"} · ${r.message}"
            }
            AutomationLog.log(context, "Plan finished: ${results.count { it.ok }}/${plan.steps.size} steps OK")
            refresh()
        }
    }

    fun launchScreenConsent() {
        val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
        if (mpm == null) {
            AutomationLog.log(context, "Screen capture is not available on this device")
            return
        }
        runCatching { projectionLauncher.launch(mpm.createScreenCaptureIntent()) }
            .onFailure { AutomationLog.log(context, "Could not open screen capture consent: ${it.message}") }
    }

    Scaffold(
        containerColor = InayaBg,
        topBar = {
            TopAppBar(
                title = { Text("Automation & Awareness") },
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            val accessibilityOn = remember(refreshTick) { InayaAccessibilityService.isEnabled(context) }

            CardBox("Permission & OEM readiness", "Check Accessibility, screen capture, overlay, notifications and battery optimization.") {
                OutlinedButton(
                    onClick = onOpenReadiness,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("Open Readiness screen") }
            }

            CardBox(
                "Screen awareness (opt-in)",
                "Uses Android MediaProjection after you grant consent. While active, a notification and a floating indicator show that capture is on. Tap the indicator or Stop to end it."
            ) {
                Text(
                    text = if (captureActive) "Status: capturing screen" else "Status: not capturing",
                    color = if (captureActive) InayaPeachSoft else InayaOnSurfaceDim,
                    fontWeight = FontWeight.Medium
                )
                Text("Last capture: $lastCapture", color = InayaOnSurfaceDim, style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { launchScreenConsent() },
                        enabled = !captureActive,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("Start", fontSize = 13.sp) }
                    OutlinedButton(
                        onClick = {
                            ScreenCaptureService.capture(context)
                            AutomationLog.log(context, "Capture requested")
                        },
                        enabled = captureActive,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("Capture now", fontSize = 13.sp) }
                    OutlinedButton(
                        onClick = {
                            ScreenCaptureService.stop(context)
                            AutomationLog.log(context, "Stop requested")
                            refresh()
                        },
                        enabled = captureActive,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = InayaError)
                    ) { Text("Stop", fontSize = 13.sp) }
                }
            }

            CardBox(
                "Accessibility action engine",
                "Commands: tap:<x>,<y> · tap <label> · scroll:<up|down> · back · type:<text> · open:<package|label> · capture"
            ) {
                Text(
                    text = if (accessibilityOn) "Accessibility service: ON" else "Accessibility service: OFF. Enable it in Readiness.",
                    color = if (accessibilityOn) InayaSage else InayaError,
                    style = MaterialTheme.typography.bodySmall
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Dry-run / confirmation mode", color = InayaOnSurface, fontWeight = FontWeight.Medium)
                        Text(
                            "Blocks destructive steps (send, pay, delete, order) and asks for confirmation before running them.",
                            color = InayaOnSurfaceDim,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Switch(
                        checked = dryRun,
                        onCheckedChange = {
                            dryRun = it
                            AccessibilityActionEngine.setDryRun(context, it)
                            AutomationLog.log(context, if (it) "Dry-run mode ON" else "Dry-run mode OFF (confirmation still required)")
                        }
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Kill switch", color = InayaOnSurface, fontWeight = FontWeight.Medium)
                        Text(
                            "Stops screen capture and blocks all actions and tasks. Also: press Volume Down 3 times quickly while Accessibility is on.",
                            color = InayaOnSurfaceDim,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (killEngaged) {
                        OutlinedButton(onClick = {
                            KillSwitch.disengage(context)
                            refresh()
                        }, shape = RoundedCornerShape(14.dp)) { Text("Reset", fontSize = 12.sp) }
                    } else {
                        OutlinedButton(
                            onClick = {
                                KillSwitch.engage(context)
                                refresh()
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = InayaError)
                        ) { Text("Stop all", fontSize = 12.sp) }
                    }
                }
                if (killEngaged) {
                    Text("Kill switch is ON. Actions and tasks are blocked.", color = InayaError, style = MaterialTheme.typography.bodySmall)
                }
                OutlinedTextField(
                    value = command,
                    onValueChange = { command = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Test command") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp)
                )
                Button(
                    onClick = {
                        val cmd = command.trim()
                        if (cmd.isNotEmpty()) {
                            if (AccessibilityActionEngine.isDestructive(cmd) && !dryRun) {
                                pendingConfirm = cmd
                            } else {
                                scope.launch { AccessibilityActionEngine.runCommand(context, cmd, false) }
                            }
                        }
                    },
                    enabled = command.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("Run command") }
            }

            CardBox(
                "Multi-step task planner (dry-run preview)",
                "Write a request with one command per line, or separate steps with ';', 'then' or '→'. Supported: open:<app>, tap:<x>,<y>, tap <label>, type:<text>, scroll:<up|down>, back, capture. Preview first, then run. Destructive steps need explicit confirmation."
            ) {
                OutlinedTextField(
                    value = planRequest,
                    onValueChange = { planRequest = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Automation request") },
                    placeholder = { Text("open:com.whatsapp\ntap Search\ntype:hello\ntap Send") },
                    shape = RoundedCornerShape(14.dp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            val plan = TaskPlanner.plan(planRequest)
                            currentPlan = plan
                            planResults = emptyList()
                            if (plan.steps.isEmpty()) {
                                AutomationLog.log(context, "Dry-run preview: no steps found")
                            } else {
                                plan.steps.forEach { step -> AutomationLog.log(context, "Preview · ${step.previewLine()}") }
                                plan.warnings.forEach { w -> AutomationLog.log(context, "Plan warning: $w") }
                            }
                        },
                        enabled = planRequest.isNotBlank(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("Preview (dry run)", fontSize = 12.sp) }
                    Button(
                        onClick = {
                            val plan = currentPlan ?: TaskPlanner.plan(planRequest).also { currentPlan = it }
                            when {
                                plan.steps.isEmpty() -> AutomationLog.log(context, "Plan not run: no steps found")
                                !plan.canRun -> AutomationLog.log(context, "Plan not run: fix invalid steps first")
                                plan.hasDestructive -> showPlanConfirm = true
                                else -> runPlan(plan, confirmed = false)
                            }
                        },
                        enabled = currentPlan != null,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("Run plan", fontSize = 12.sp) }
                }
                currentPlan?.let { plan ->
                    Text(
                        text = "Dry-run preview · ${plan.steps.size} step(s)",
                        color = InayaOnSurface,
                        fontWeight = FontWeight.Medium
                    )
                    if (plan.steps.isEmpty()) {
                        Text("No steps yet.", color = InayaOnSurfaceDim, style = MaterialTheme.typography.bodySmall)
                    }
                    plan.steps.forEach { step ->
                        Text(
                            text = step.previewLine(),
                            color = if (!step.valid) InayaError else if (step.destructive) InayaPeachSoft else InayaOnSurfaceDim,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    plan.warnings.forEach { warning ->
                        Text("Warning: $warning", color = InayaError, style = MaterialTheme.typography.bodySmall)
                    }
                    if (plan.hasDestructive && dryRun) {
                        Text(
                            "Dry-run is ON: destructive steps stay blocked. Turn off dry-run and confirm to run them.",
                            color = InayaOnSurfaceDim,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                if (planResults.isNotEmpty()) {
                    Text("Last run", color = InayaOnSurface, fontWeight = FontWeight.Medium)
                    planResults.forEach { line ->
                        Text(line, color = InayaOnSurfaceDim, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            CardBox(
                "Notification & clipboard intelligence (opt-in)",
                "Quick actions: summarize, translate, draft reply and link check for allowed notifications and copied text. OTPs, passwords, banking/payment fields and sensitive notifications are always blocked. Nothing is captured until you turn this on."
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Quick actions for notifications and clipboard", color = InayaOnSurface, fontWeight = FontWeight.Medium)
                        Text(
                            if (intelEnabled) "Status: ON" else "Status: OFF (opt-in)",
                            color = if (intelEnabled) InayaSage else InayaOnSurfaceDim,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Switch(
                        checked = intelEnabled,
                        onCheckedChange = {
                            NotificationIntel.setEnabled(context, it)
                            refresh()
                        }
                    )
                }
                Text(
                    text = if (listenerOn) "Notification access: ON" else "Notification access: OFF. Turn it on in system settings for Inaya.",
                    color = if (listenerOn) InayaSage else InayaError,
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }.onFailure { AutomationLog.log(context, "Could not open notification access settings: ${it.message}") }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("Open notification access settings", fontSize = 13.sp) }
                Text(intelStatus, color = InayaOnSurfaceDim, style = MaterialTheme.typography.bodySmall)

                val latest = intelLatest
                if (latest != null) {
                    Text(
                        "Latest ${latest.kindLabel} · ${latest.sourceLabel} · ${latest.timeLabel}",
                        color = InayaOnSurface,
                        fontWeight = FontWeight.Medium,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        latest.text.take(400),
                        color = InayaOnSurfaceDim,
                        style = MaterialTheme.typography.bodySmall,
                        lineHeight = 17.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        QuickAction.entries.take(2).forEach { action ->
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        quickBusy = true
                                        val llm = (context.applicationContext as? InayaApp)?.container?.llmEngine
                                        quickResult = QuickActions.run(context, action, latest.text, llm)
                                        quickBusy = false
                                    }
                                },
                                enabled = !quickBusy,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f)
                            ) { Text(action.label, fontSize = 12.sp) }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        QuickAction.entries.drop(2).forEach { action ->
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        quickBusy = true
                                        val llm = (context.applicationContext as? InayaApp)?.container?.llmEngine
                                        quickResult = QuickActions.run(context, action, latest.text, llm)
                                        quickBusy = false
                                    }
                                },
                                enabled = !quickBusy,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f)
                            ) { Text(action.label, fontSize = 12.sp) }
                        }
                    }
                    if (quickBusy) {
                        Text("Running quick action…", color = InayaOnSurfaceDim, style = MaterialTheme.typography.bodySmall)
                    }
                    quickResult?.let { result ->
                        Text("Quick action result", color = InayaOnSurface, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodyMedium)
                        Text(result, color = InayaOnSurfaceDim, style = MaterialTheme.typography.bodySmall, lineHeight = 17.sp)
                    }
                } else {
                    Text("No captured item yet. Allow a source, then copy text or wait for a notification.", color = InayaOnSurfaceDim, style = MaterialTheme.typography.bodySmall)
                }
                OutlinedButton(
                    onClick = {
                        val text = ClipboardWatcher(context).readNow()
                        if (text == null) {
                            NotificationIntel.setStatus("Clipboard is empty or unreadable. Android only allows clipboard reads while Inaya is in front.")
                            AutomationLog.log(context, "Clipboard read: empty or not readable")
                        } else {
                            AutomationLog.log(context, "Clipboard read requested")
                        }
                        refresh()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("Read clipboard now", fontSize = 13.sp) }

                Text("Per-source allow / block", color = InayaOnSurface, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodyMedium)
                if (intelSources.isEmpty()) {
                    Text(
                        "No sources seen yet. Sources appear here when a notification arrives (Notification access must be on). New sources stay blocked until you allow them.",
                        color = InayaOnSurfaceDim,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                intelSources.forEach { source ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(source.label, color = InayaOnSurface, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                "${source.packageName} · ${if (source.allowed) "Allowed" else "Blocked"}",
                                color = if (source.allowed) InayaSage else InayaOnSurfaceDim,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Switch(
                            checked = source.allowed,
                            onCheckedChange = { allowed ->
                                NotificationIntel.setSourceAllowed(context, source.packageName, allowed)
                                refresh()
                            }
                        )
                    }
                }
            }

            CardBox("Scheduled tasks", "Saved tasks fire at the chosen local time. If the device is locked or the action is blocked, Inaya logs a clear status and shows a notification instead of crashing.") {
                if (tasks.isEmpty()) {
                    Text("No scheduled tasks yet.", color = InayaOnSurfaceDim, style = MaterialTheme.typography.bodySmall)
                }
                tasks.forEach { task ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(task.goal, color = InayaOnSurface, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            val extra = buildString {
                                append(TaskRepository.formatTime(task.triggerAtMillis))
                                if (task.repeatDaily) append(" · daily")
                                if (task.targetAppPackage.isNotBlank()) append(" · app: ${task.targetAppPackage}")
                            }
                            Text(extra, color = InayaOnSurfaceDim, style = MaterialTheme.typography.bodySmall)
                        }
                        IconButton(onClick = {
                            TaskRepository.remove(context, task.id)
                            refresh()
                        }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Remove task", tint = InayaError, modifier = Modifier.size(16.dp))
                        }
                    }
                }
                Button(
                    onClick = { showAddTask = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("Add scheduled task") }
            }

            CardBox(
                "Thermal governor",
                "Watches battery level, charging, battery temperature and Android thermal status. On low battery (15% or less, not charging) or high heat (40°C or more, or thermal status moderate or worse), Inaya lowers avatar FPS, pauses background check-ins and slows screen capture."
            ) {
                Text(
                    text = "Status: ${governor.statusLabel}",
                    color = if (governor.throttled) InayaPeachSoft else InayaSage,
                    fontWeight = FontWeight.Medium
                )
                val batteryLabel = if (governor.batteryPercent >= 0) "${governor.batteryPercent}%" else "unknown"
                val tempLabel = if (governor.temperatureC > 0f) String.format(java.util.Locale.US, "%.1f°C", governor.temperatureC) else "unknown"
                Text(
                    text = "Battery: $batteryLabel · ${if (governor.charging) "charging" else "not charging"} · Temp: $tempLabel · Thermal: ${governor.thermalLabel}",
                    color = InayaOnSurfaceDim,
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "Avatar FPS: ${governor.avatarFps} · Background check-ins: ${if (governor.checkInsAllowed) "on" else "paused"} · Capture cooldown: ${governor.captureCooldownMs / 1000}s",
                    color = InayaOnSurfaceDim,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            CardBox(
                "Action & API Failure Timeline",
                "Last failures with the screen state at that moment: selector misses, action errors, and API 429, timeout, auth or network errors with provider, model and masked key hint."
            ) {
                if (failures.isEmpty()) {
                    Text("No failures recorded yet.", color = InayaOnSurfaceDim, style = MaterialTheme.typography.bodySmall)
                } else {
                    failures.takeLast(8).asReversed().forEach { entry ->
                        Text(
                            text = entry.summary(),
                            color = InayaOnSurfaceDim,
                            style = MaterialTheme.typography.bodySmall,
                            lineHeight = 17.sp
                        )
                    }
                }
                TextButton(onClick = {
                    FailureTimeline.clear()
                    AutomationLog.log(context, "Failure timeline cleared")
                }) { Text("Clear timeline", fontSize = 12.sp) }
            }

            CardBox("Status log", "Recent automation, capture and task status lines.") {
                Text(
                    text = if (logLines.isEmpty()) "No events yet." else logLines.takeLast(14).joinToString("\n"),
                    color = InayaOnSurfaceDim,
                    style = MaterialTheme.typography.bodySmall,
                    lineHeight = 17.sp
                )
                TextButton(onClick = {
                    AutomationLog.clear(context)
                    AutomationLog.log(context, "Log cleared")
                }) { Text("Clear log", fontSize = 12.sp) }
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    pendingConfirm?.let { cmd ->
        AlertDialog(
            onDismissRequest = { pendingConfirm = null },
            title = { Text("Confirm action") },
            text = { Text("This step can send, pay or delete. Run it?\n\n$cmd") },
            confirmButton = {
                TextButton(onClick = {
                    pendingConfirm = null
                    scope.launch { AccessibilityActionEngine.runCommand(context, cmd, true) }
                }) { Text("Run", color = InayaError) }
            },
            dismissButton = {
                TextButton(onClick = { pendingConfirm = null }) { Text("Cancel") }
            }
        )
    }

    if (showPlanConfirm) {
        val plan = currentPlan
        AlertDialog(
            onDismissRequest = { showPlanConfirm = false },
            title = { Text("Confirm plan") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("This plan has steps that can send, pay, submit or delete. Confirm that you want to run them.")
                    plan?.destructiveSteps?.forEach { step ->
                        Text(step.previewLine(), color = InayaError, style = MaterialTheme.typography.bodySmall)
                    }
                    if (dryRun) {
                        Text(
                            "Dry-run is ON, so destructive steps will still be blocked.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showPlanConfirm = false
                    if (plan != null) runPlan(plan, confirmed = true)
                }) { Text("Run plan", color = InayaError) }
            },
            dismissButton = {
                TextButton(onClick = { showPlanConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (showAddTask) {
        AddTaskDialog(
            onDismiss = { showAddTask = false },
            onSave = { goal, timeText, appPkg, repeatDaily ->
                val parsed = parseTaskTime(timeText)
                if (goal.isBlank() || parsed == null) {
                    AutomationLog.log(context, "Task not saved: enter a goal and time as HH:mm")
                    false
                } else {
                    val trigger = TaskRepository.nextTrigger(parsed.first, parsed.second)
                    TaskRepository.add(
                        context,
                        ScheduledTask(
                            id = UUID.randomUUID().toString(),
                            goal = goal.trim(),
                            triggerAtMillis = trigger,
                            targetAppPackage = appPkg.trim(),
                            repeatDaily = repeatDaily
                        )
                    )
                    refresh()
                    true
                }
            }
        )
    }
}

@Composable
private fun AddTaskDialog(
    onDismiss: () -> Unit,
    onSave: (goal: String, timeText: String, appPkg: String, repeatDaily: Boolean) -> Boolean
) {
    var goal by remember { mutableStateOf("") }
    var timeText by remember { mutableStateOf("09:00") }
    var appPkg by remember { mutableStateOf("") }
    var repeatDaily by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New scheduled task") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = goal,
                    onValueChange = { goal = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Goal prompt") },
                    shape = RoundedCornerShape(14.dp)
                )
                OutlinedTextField(
                    value = timeText,
                    onValueChange = { timeText = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Time (HH:mm, 24h)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                    shape = RoundedCornerShape(14.dp)
                )
                OutlinedTextField(
                    value = appPkg,
                    onValueChange = { appPkg = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Target app package or name (optional)") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp)
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Repeat daily", color = InayaOnSurface, modifier = Modifier.weight(1f))
                    Switch(checked = repeatDaily, onCheckedChange = { repeatDaily = it })
                }
                if (error != null) {
                    Text(error ?: "", color = InayaError, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (parseTaskTime(timeText) == null || goal.isBlank()) {
                    error = "Enter a goal and a time like 09:30"
                } else if (onSave(goal, timeText, appPkg, repeatDaily)) {
                    onDismiss()
                } else {
                    error = "Could not save task"
                }
            }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private fun parseTaskTime(text: String): Pair<Int, Int>? {
    val m = Regex("^(\\d{1,2}):(\\d{2})$").find(text.trim()) ?: return null
    val h = m.groupValues[1].toIntOrNull() ?: return null
    val min = m.groupValues[2].toIntOrNull() ?: return null
    if (h !in 0..23 || min !in 0..59) return null
    return h to min
}

@Composable
private fun CardBox(title: String, subtitle: String?, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = InayaSurface,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.07f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = InayaOnSurface)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = InayaOnSurfaceDim)
            }
            content()
        }
    }
}
