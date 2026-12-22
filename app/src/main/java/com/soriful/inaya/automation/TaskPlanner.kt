// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya.automation

/**
 * Turns a multi-step automation request into an ordered plan.
 * It never executes anything: the Automation screen shows the plan as a dry-run
 * preview, and only an explicit user action sends it to AccessibilityActionEngine.
 */
object TaskPlanner {
    const val MAX_PLAN_STEPS = AccessibilityActionEngine.MAX_STEPS
    const val LOOP_REPEAT_LIMIT = AccessibilityActionEngine.MAX_REPEAT

    data class PlanStep(
        val index: Int,
        val command: String,
        val action: String?,
        val argument: String,
        val title: String,
        val target: String,
        val destructive: Boolean,
        val maxAttempts: Int = AccessibilityActionEngine.MAX_ATTEMPTS
    ) {
        val valid: Boolean get() = action != null

        /** One dry-run preview row: what the step will touch and its limits. */
        fun previewLine(): String {
            val badge = when {
                !valid -> " [invalid]"
                destructive -> " [confirm]"
                else -> ""
            }
            val retries = (maxAttempts - 1).coerceAtLeast(0)
            return "${index + 1}. $title: $target$badge · ${AccessibilityActionEngine.STEP_TIMEOUT_MS / 1000}s timeout, up to $retries retry"
        }
    }

    data class TaskPlan(
        val request: String,
        val steps: List<PlanStep>,
        val warnings: List<String>
    ) {
        val commands: List<String> get() = steps.map { it.command }
        val hasDestructive: Boolean get() = steps.any { it.destructive }
        val canRun: Boolean get() = steps.isNotEmpty() && steps.all { it.valid }
        val destructiveSteps: List<PlanStep> get() = steps.filter { it.destructive }
    }

    /** Splits on lines, semicolons and " then " (never inside a type: step), then strips list numbering. */
    fun splitRequest(request: String): List<String> {
        val chunks = ArrayList<String>()
        request.lines().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach
            val parts = if (line.startsWith("type:", ignoreCase = true)) {
                listOf(line)
            } else {
                line.split(';', '→').flatMap { piece ->
                    if (piece.trim().startsWith("type:", ignoreCase = true)) listOf(piece)
                    else piece.split(Regex("\\s+then\\s+", RegexOption.IGNORE_CASE))
                }
            }
            parts.forEach { piece ->
                val cleaned = piece.trim()
                    .replace(Regex("^\\s*(?:\\d+[.)]|[-*•])\\s*"), "")
                    .replace(Regex("^->\\s*"), "")
                    .trim()
                if (cleaned.isNotEmpty()) chunks.add(cleaned)
            }
        }
        return chunks
    }

    private fun normalize(chunk: String): String {
        val lower = chunk.trim().lowercase()
        return when (lower) {
            "press back", "go back" -> "back"
            "screenshot", "capture screen" -> "capture"
            else -> chunk.trim()
        }
    }

    /** Builds an ordered plan with per-step descriptions and safety warnings. */
    fun plan(request: String): TaskPlan {
        val chunks = splitRequest(request)
        val warnings = ArrayList<String>()
        if (chunks.isEmpty()) {
            warnings.add("No steps found. Enter one command per line or separate steps with ';'.")
            return TaskPlan(request, emptyList(), warnings)
        }
        if (chunks.size > MAX_PLAN_STEPS) {
            warnings.add("The request has ${chunks.size} steps. Only the first $MAX_PLAN_STEPS steps are kept.")
        }
        val kept = chunks.take(MAX_PLAN_STEPS)
        val repeatCounts = HashMap<String, Int>()
        val steps = kept.mapIndexed { i, raw ->
            val command = normalize(raw)
            val parsed = AccessibilityActionEngine.parseCommand(command)
            val action = parsed?.first
            val arg = parsed?.second.orEmpty()
            val destructive = AccessibilityActionEngine.isDestructive(command)
            val (title, target) = describe(action, arg)
            val key = command.lowercase()
            val seen = (repeatCounts[key] ?: 0) + 1
            repeatCounts[key] = seen
            if (action == null) {
                warnings.add("Step ${i + 1} is not a command the action engine understands: $command")
            }
            if (seen > LOOP_REPEAT_LIMIT) {
                warnings.add("Step ${i + 1} repeats more than $LOOP_REPEAT_LIMIT times. Loop protection will abort the plan.")
            }
            PlanStep(
                index = i,
                command = command,
                action = action,
                argument = arg,
                title = title,
                target = target,
                destructive = destructive
            )
        }
        if (steps.any { it.destructive }) {
            warnings.add("This plan has destructive steps. Confirm explicitly before running them.")
        }
        return TaskPlan(request, steps, warnings)
    }

    private fun describe(action: String?, arg: String): Pair<String, String> = when (action) {
        "open" -> "Open app" to arg.ifBlank { "(missing app name)" }
        "tap_text" -> "Tap text" to "\"${arg.ifBlank { "(missing label)" }}\""
        "tap" -> "Tap screen" to "at $arg"
        "scroll" -> "Scroll" to (if (arg.lowercase() in listOf("down", "forward", "up_page")) "down" else "up")
        "back" -> "Press Back" to "system back button"
        "capture" -> "Capture screen" to "current screen frame"
        "type" -> "Type text" to "\"${arg.take(80)}\""
        else -> "Unknown step" to "not a supported command"
    }
}
