// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya.automation

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import com.soriful.inaya.accessibility.InayaAccessibilityService
import com.soriful.inaya.debug.FailureTimeline
import com.soriful.inaya.screen.ScreenCaptureService
import com.soriful.inaya.screen.ScreenCaptureState
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Safe, bounded accessibility action runner.
 * Supports tap, tap by text, scroll, back, text input and app launch.
 * Guardrails: global kill switch, dry-run/confirmation for destructive steps,
 * per-step timeout, per-run step cap and repeated-step loop detection.
 */
object AccessibilityActionEngine {
    const val STEP_TIMEOUT_MS = 8000L
    const val MAX_STEPS = 20
    const val MAX_RETRIES = 1
    const val MAX_ATTEMPTS = MAX_RETRIES + 1
    const val MAX_REPEAT = 3

    data class StepResult(
        val ok: Boolean,
        val message: String,
        val needsConfirmation: Boolean = false
    )

    private val destructiveWords = listOf(
        "send", "send message", "submit", "post", "publish", "pay", "payment", "buy",
        "order", "purchase", "checkout", "transfer", "delete", "remove", "erase",
        "confirm", "uninstall", "call", "whatsapp", "email",
        "পাঠাও", "পাঠান", "পেমেন্ট", "টাকা", "কিনো", "কিনুন", "ডিলিট", "মুছে", "অর্ডার"
    )

    fun dryRunEnabled(context: Context): Boolean =
        runCatching { AutomationPrefs.get(context).getBoolean(AutomationPrefs.KEY_DRY_RUN, true) }.getOrDefault(true)

    fun setDryRun(context: Context, enabled: Boolean) {
        AutomationPrefs.get(context).edit().putBoolean(AutomationPrefs.KEY_DRY_RUN, enabled).apply()
    }

    fun isDestructive(command: String): Boolean {
        val lower = command.lowercase()
        return destructiveWords.any { lower.contains(it) }
    }

    /** Command grammar: back | scroll:<up|down> | tap:<x>,<y> | tap_text:<label> | tap <label> | type:<text> | open:<package|label> */
    fun parseCommand(raw: String): Pair<String, String>? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val lower = trimmed.lowercase()
        return when {
            lower == "back" -> "back" to ""
            lower == "capture" -> "capture" to ""
            lower.startsWith("tap_text:") -> "tap_text" to trimmed.substringAfter(':').trim()
            lower.startsWith("tap:") -> "tap" to trimmed.substringAfter(':').trim()
            lower.startsWith("tap ") -> "tap_text" to trimmed.substring(4).trim()
            lower.startsWith("scroll:") -> "scroll" to trimmed.substringAfter(':').trim()
            lower.startsWith("scroll ") -> "scroll" to trimmed.substring(7).trim()
            lower.startsWith("type:") -> "type" to trimmed.substringAfter(':').trim()
            lower.startsWith("type ") -> "type" to trimmed.substring(5).trim()
            lower.startsWith("open:") -> "open" to trimmed.substringAfter(':').trim()
            lower.startsWith("open ") -> "open" to trimmed.substring(5).trim()
            else -> null
        }
    }

    /** Runs one command string with all guardrails. Never throws. */
    suspend fun runCommand(context: Context, rawCommand: String, confirmed: Boolean = false): StepResult {
        val results = runSequence(context, listOf(rawCommand), confirmed)
        return results.firstOrNull() ?: StepResult(false, "Nothing to run")
    }

    /** Runs commands one by one with kill-switch, timeout, step cap and loop protection. */
    suspend fun runSequence(context: Context, commands: List<String>, confirmed: Boolean = false): List<StepResult> {
        val out = ArrayList<StepResult>()
        val repeatCounts = HashMap<String, Int>()
        val dryRun = dryRunEnabled(context)
        var stepCount = 0
        for (raw in commands) {
            if (stepCount >= MAX_STEPS) {
                val msg = "Blocked: step cap reached ($MAX_STEPS steps)"
                AutomationLog.log(context, msg)
                out.add(StepResult(false, msg))
                break
            }
            if (KillSwitch.isEngaged(context)) {
                val msg = "Blocked: kill switch is on"
                AutomationLog.log(context, msg)
                out.add(StepResult(false, msg))
                break
            }
            val key = raw.trim().lowercase()
            val seen = (repeatCounts[key] ?: 0) + 1
            repeatCounts[key] = seen
            if (seen > MAX_REPEAT) {
                val msg = "Blocked: loop protection (same step repeated more than $MAX_REPEAT times)"
                AutomationLog.log(context, msg)
                out.add(StepResult(false, msg))
                break
            }
            stepCount++
            val parsed = parseCommand(raw)
            if (parsed == null) {
                val msg = "Unknown command: $raw"
                AutomationLog.log(context, msg)
                out.add(StepResult(false, msg))
                continue
            }
            if (isDestructive(raw) && (dryRun || !confirmed)) {
                val msg = if (dryRun) {
                    "Dry-run: blocked destructive action (${parsed.first}). Turn off dry-run and confirm to run it."
                } else {
                    "Confirmation needed for destructive action (${parsed.first})"
                }
                AutomationLog.log(context, msg)
                out.add(StepResult(false, msg, needsConfirmation = !dryRun))
                continue
            }
            var result: StepResult? = null
            var attempt = 0
            while (attempt < MAX_ATTEMPTS) {
                // Kill switch is checked before every step and every retry, so an abort is instant.
                if (KillSwitch.isEngaged(context)) {
                    val msg = "Blocked: kill switch is on"
                    AutomationLog.log(context, msg)
                    out.add(StepResult(false, msg))
                    return out
                }
                attempt++
                val tryResult = withTimeoutOrNull(STEP_TIMEOUT_MS) {
                    execute(context, parsed.first, parsed.second)
                } ?: StepResult(false, "Step timeout after ${STEP_TIMEOUT_MS} ms (${parsed.first})")
                result = tryResult
                if (tryResult.ok) break
                if (attempt < MAX_ATTEMPTS) {
                    AutomationLog.log(context, "Retry $attempt/$MAX_RETRIES for step: ${parsed.first}")
                }
            }
            val finalResult = result ?: StepResult(false, "Step did not run (${parsed.first})")
            AutomationLog.log(context, (if (finalResult.ok) "OK: " else "Blocked: ") + finalResult.message)
            if (!finalResult.ok) {
                FailureTimeline.recordActionFailure("${parsed.first}: ${parsed.second.take(60)}", finalResult.message)
            }
            out.add(finalResult)
        }
        return out
    }

    private suspend fun execute(context: Context, action: String, arg: String): StepResult {
        val service = InayaAccessibilityService.instance
        if (service == null) {
            return StepResult(false, "Accessibility service is off. Enable Inaya in Android Accessibility settings.")
        }
        return when (action) {
            "back" -> {
                val ok = service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                StepResult(ok, if (ok) "Back pressed" else "Back action failed")
            }
            "capture" -> {
                if (!ScreenCaptureState.active.value) {
                    StepResult(false, "Screen capture is not active. Start it from the Automation screen first.")
                } else {
                    ScreenCaptureService.capture(context)
                    StepResult(true, "Screen capture requested (see Automation log for the saved frame)")
                }
            }
            "open" -> openApp(context, arg)
            "tap" -> {
                val parts = arg.split(',').map { it.trim() }
                val x = parts.getOrNull(0)?.toFloatOrNull()
                val y = parts.getOrNull(1)?.toFloatOrNull()
                if (x == null || y == null) return StepResult(false, "tap needs coordinates: tap:<x>,<y>")
                val ok = tapGesture(service, x, y)
                StepResult(ok, if (ok) "Tapped at $x,$y" else "Tap failed at $x,$y")
            }
            "tap_text" -> {
                if (arg.isBlank()) return StepResult(false, "tap_text needs a label")
                val node = findNodeByText(service.rootInActiveWindow, arg)
                    ?: return StepResult(false, "Text not found on screen: $arg")
                var clickable: AccessibilityNodeInfo? = node
                var up = 0
                while (clickable != null && !clickable.isClickable && up < 4) {
                    clickable = clickable.parent
                    up++
                }
                val clicked = clickable?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
                if (clicked) return StepResult(true, "Tapped text: $arg")
                val rect = Rect()
                node.getBoundsInScreen(rect)
                if (rect.width() <= 0 || rect.height() <= 0) return StepResult(false, "Text has no tappable area: $arg")
                val ok = tapGesture(service, rect.exactCenterX(), rect.exactCenterY())
                StepResult(ok, if (ok) "Tapped text: $arg" else "Tap on text failed: $arg")
            }
            "scroll" -> {
                val down = arg.lowercase() in listOf("down", "forward", "up_page")
                val scrollable = findScrollable(service.rootInActiveWindow)
                if (scrollable != null) {
                    val action = if (down) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                    val ok = scrollable.performAction(action)
                    if (ok) return StepResult(true, "Scrolled ${if (down) "down" else "up"}")
                }
                val dm = service.resources.displayMetrics
                val cx = dm.widthPixels / 2f
                val ok = if (down) {
                    swipeGesture(service, cx, dm.heightPixels * 0.72f, cx, dm.heightPixels * 0.28f)
                } else {
                    swipeGesture(service, cx, dm.heightPixels * 0.28f, cx, dm.heightPixels * 0.72f)
                }
                StepResult(ok, if (ok) "Scrolled ${if (down) "down" else "up"} with gesture" else "Scroll failed")
            }
            "type" -> {
                if (arg.isBlank()) return StepResult(false, "type needs text")
                val focused = service.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: findEditable(service.rootInActiveWindow)
                if (focused == null) return StepResult(false, "No text field is focused")
                val args = Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, arg)
                }
                val ok = focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                StepResult(ok, if (ok) "Typed ${arg.length} characters" else "Text input failed on focused field")
            }
            else -> StepResult(false, "Unsupported action: $action")
        }
    }

    private fun findNodeByText(root: AccessibilityNodeInfo?, label: String): AccessibilityNodeInfo? {
        if (root == null) return null
        val needle = label.lowercase()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.addLast(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 300) {
            val node = queue.removeFirst()
            visited++
            val text = node.text?.toString().orEmpty()
            val desc = node.contentDescription?.toString().orEmpty()
            if (text.lowercase().contains(needle) || desc.lowercase().contains(needle)) return node
            for (i in 0 until node.childCount) {
                val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
                queue.addLast(child)
            }
        }
        return null
    }

    private fun findScrollable(root: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (root == null) return null
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.addLast(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 300) {
            val node = queue.removeFirst()
            visited++
            if (node.isScrollable) return node
            for (i in 0 until node.childCount) {
                val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
                queue.addLast(child)
            }
        }
        return null
    }

    private fun findEditable(root: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (root == null) return null
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.addLast(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 300) {
            val node = queue.removeFirst()
            visited++
            if (node.isEditable) return node
            for (i in 0 until node.childCount) {
                val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
                queue.addLast(child)
            }
        }
        return null
    }

    private suspend fun tapGesture(service: AccessibilityService, x: Float, y: Float): Boolean {
        return withTimeoutOrNull(STEP_TIMEOUT_MS) {
            suspendCancellableCoroutine { cont ->
                val path = Path().apply { moveTo(x, y) }
                val stroke = GestureDescription.StrokeDescription(path, 0, 60)
                val desc = GestureDescription.Builder().addStroke(stroke).build()
                val dispatched = service.dispatchGesture(desc, object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(true)
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(false)
                    }
                }, null)
                if (!dispatched && cont.isActive) cont.resume(false)
            }
        } ?: false
    }

    private suspend fun swipeGesture(
        service: AccessibilityService,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float
    ): Boolean {
        return withTimeoutOrNull(STEP_TIMEOUT_MS) {
            suspendCancellableCoroutine { cont ->
                val path = Path().apply {
                    moveTo(x1, y1)
                    lineTo(x2, y2)
                }
                val stroke = GestureDescription.StrokeDescription(path, 0, 240)
                val desc = GestureDescription.Builder().addStroke(stroke).build()
                val dispatched = service.dispatchGesture(desc, object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(true)
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(false)
                    }
                }, null)
                if (!dispatched && cont.isActive) cont.resume(false)
            }
        } ?: false
    }

    /** Launches an app by package name or visible label. Used by commands and scheduled tasks. */
    fun openApp(context: Context, target: String): StepResult {
        val trimmed = target.trim()
        if (trimmed.isEmpty()) return StepResult(false, "open needs a package name or app name")
        val pm = context.packageManager
        var launch = runCatching { pm.getLaunchIntentForPackage(trimmed) }.getOrNull()
        if (launch == null) {
            val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val matches = runCatching { pm.queryIntentActivities(main, 0) }.getOrDefault(emptyList())
            val hit = matches.firstOrNull { ri ->
                ri.loadLabel(pm).toString().equals(trimmed, ignoreCase = true) ||
                    ri.loadLabel(pm).toString().contains(trimmed, ignoreCase = true) ||
                    ri.activityInfo.packageName.equals(trimmed, ignoreCase = true)
            }
            if (hit != null) launch = pm.getLaunchIntentForPackage(hit.activityInfo.packageName)
        }
        if (launch == null) return StepResult(false, "App not found: $trimmed")
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            val launcher: Context = InayaAccessibilityService.instance ?: context
            launcher.startActivity(launch)
            StepResult(true, "Opened app: $trimmed")
        } catch (t: Throwable) {
            StepResult(false, "Could not open app $trimmed: ${t.message ?: t.javaClass.simpleName} (OEM background start may be blocked)")
        }
    }
}
