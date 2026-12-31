package com.jarvis.assistant.cursor.intelligence

import com.jarvis.assistant.cursor.CursorActionState

/**
 * Component #10 — Cursor Task Context Manager.
 * Parses multi-step instructions (e.g. "Open Settings and then open Display settings") into
 * ordered [CursorTaskStep]s and synchronizes step advancement with real screen transitions.
 */
class CursorTaskContextManager {

    @Volatile
    var activeTask: CursorTaskContext? = null
        private set

    fun startTask(taskId: String, goal: String): CursorTaskContext {
        val steps = parseGoalSteps(goal)
        val ctx = CursorTaskContext(
            taskId = taskId,
            fullGoal = goal.trim(),
            steps = steps,
            currentStepIndex = 0,
            waitingForScreenChange = false,
        )
        activeTask = ctx
        return ctx
    }

    fun activeStepOrAdHoc(query: String, action: CursorActionState): CursorTaskStep {
        val currentTask = activeTask
        val existing = currentTask?.currentStep
        if (currentTask != null && existing != null && !currentTask.isFinished) return existing
        return CursorTaskStep(
            stepIndex = 0,
            rawInstruction = query,
            targetQuery = cleanStepQuery(query),
            desiredAction = action,
        )
    }

    fun markPendingScreenTransition() {
        val cur = activeTask ?: return
        activeTask = cur.copy(waitingForScreenChange = true)
    }

    fun onScreenTransitioned() {
        val cur = activeTask ?: return
        if (cur.waitingForScreenChange) {
            activeTask = cur.copy(waitingForScreenChange = false)
        }
    }

    fun markCurrentStepCompleted(waitForNextScreen: Boolean = false) {
        val cur = activeTask ?: return
        if (cur.currentStepIndex >= cur.steps.size) return
        val updated = cur.steps.mapIndexed { idx, s ->
            if (idx == cur.currentStepIndex) s.copy(completed = true) else s
        }
        val nextIdx = (cur.currentStepIndex + 1).coerceAtMost(updated.size)
        activeTask = cur.copy(
            steps = updated,
            currentStepIndex = nextIdx,
            waitingForScreenChange = waitForNextScreen && nextIdx < updated.size,
        )
    }

    fun clear() {
        activeTask = null
    }

    fun summary(): String {
        val t = activeTask ?: return "No active multi-step task"
        val cur = (t.currentStepIndex + 1).coerceAtMost(t.steps.size.coerceAtLeast(1))
        val stepText = t.currentStep?.targetQuery ?: "Completed"
        return "${t.taskId}: step $cur/${t.steps.size} ('$stepText')" +
            if (t.waitingForScreenChange) " [awaiting screen change]" else ""
    }

    companion object {
        private val STEP_SPLIT = Regex("""\s*(?:,|and then|then|after that|फिर|उसके बाद)\s+|\s+and\s+""", RegexOption.IGNORE_CASE)
        private val PREFIX_VERBS = Regex(
            """^(?:please\s+|jarvis\s+)?(?:open|tap|click|press|select|scroll to|find|search for|go to|enter|type in|focus)\s+""",
            RegexOption.IGNORE_CASE,
        )
        private val TRAILING_NOISE = Regex("""\s+(?:settings|page|screen|option|button|icon)$""", RegexOption.IGNORE_CASE)

        fun parseGoalSteps(goal: String): List<CursorTaskStep> {
            val parts = goal.split(STEP_SPLIT).map { it.trim() }.filter { it.isNotBlank() }
            if (parts.isEmpty()) {
                return listOf(CursorTaskStep(0, goal.trim(), goal.trim(), CursorActionState.CLICKING))
            }
            return parts.mapIndexed { idx, raw ->
                val action = inferAction(raw)
                val q = cleanStepQuery(raw)
                CursorTaskStep(
                    stepIndex = idx,
                    rawInstruction = raw,
                    targetQuery = q,
                    desiredAction = action,
                )
            }
        }

        fun cleanStepQuery(raw: String): String {
            var q = raw.trim()
            q = PREFIX_VERBS.replace(q, "").trim()
            if (q.split(' ').size > 1) {
                // Keep multi-word phrases intact if stripping leaves something non-empty;
                // also remove redundant trailing "settings" only if more than 1 token and followed cleanly.
                val trimmedNoise = TRAILING_NOISE.replace(q, "").trim()
                if (trimmedNoise.isNotEmpty() && !q.equals("Settings", ignoreCase = true)) {
                    q = trimmedNoise
                }
            }
            return q.ifBlank { raw.trim() }
        }

        private fun inferAction(raw: String): CursorActionState {
            val l = raw.lowercase()
            return when {
                l.startsWith("type") || l.contains("enter text") -> CursorActionState.TYPING
                l.startsWith("scroll") -> CursorActionState.SCROLLING
                l.contains("long press") || l.contains("hold") -> CursorActionState.LONG_PRESSING
                l.contains("double tap") || l.contains("double click") -> CursorActionState.DOUBLE_CLICKING
                else -> CursorActionState.CLICKING
            }
        }
    }
}
