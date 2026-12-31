package com.jarvis.assistant.tasks

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class PlanStepState { PENDING, RUNNING, COMPLETED, FAILED, PAUSED, NEEDS_CONFIRMATION, CANCELLED }

/** A single verifiable step inside a Smart Task Plan. */
data class PlanStep(
    val index: Int,
    val title: String,
    val agentName: String,
    val sensitive: Boolean = false,
    val state: PlanStepState = PlanStepState.PENDING,
    val note: String = "",
) {
    fun toJson(): JSONObject = JSONObject()
        .put("idx", index)
        .put("title", title)
        .put("agent", agentName)
        .put("sensitive", sensitive)
        .put("state", state.name)
        .put("note", note)

    companion object {
        fun fromJson(o: JSONObject): PlanStep = PlanStep(
            index = o.optInt("idx", 0),
            title = o.optString("title"),
            agentName = o.optString("agent", "Planner"),
            sensitive = o.optBoolean("sensitive", false),
            state = runCatching { PlanStepState.valueOf(o.optString("state")) }.getOrDefault(PlanStepState.PENDING),
            note = o.optString("note"),
        )
    }
}

/** Persistent multi-step execution plan supporting pause, resume, cancel, and safe retry. */
data class SmartTaskPlan(
    val id: String = UUID.randomUUID().toString(),
    val goal: String,
    val createdAt: Long = System.currentTimeMillis(),
    val paused: Boolean = false,
    val cancelled: Boolean = false,
    val steps: List<PlanStep>,
) {
    val completedCount: Int get() = steps.count { it.state == PlanStepState.COMPLETED }
    val failedCount: Int get() = steps.count { it.state == PlanStepState.FAILED }
    val pendingCount: Int get() = steps.count { it.state == PlanStepState.PENDING || it.state == PlanStepState.NEEDS_CONFIRMATION }
    val progressPercent: Int get() = if (steps.isEmpty()) 0 else (completedCount * 100) / steps.size
    val isFinished: Boolean get() = cancelled || steps.all { it.state == PlanStepState.COMPLETED || it.state == PlanStepState.CANCELLED }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("goal", goal)
        .put("createdAt", createdAt)
        .put("paused", paused)
        .put("cancelled", cancelled)
        .put("steps", JSONArray(steps.map { it.toJson() }))

    companion object {
        fun fromJson(o: JSONObject): SmartTaskPlan {
            val arr = o.optJSONArray("steps") ?: JSONArray()
            val list = (0 until arr.length()).mapNotNull { i ->
                o.optJSONArray("steps")?.optJSONObject(i)?.let(PlanStep::fromJson)
            }
            return SmartTaskPlan(
                id = o.optString("id", UUID.randomUUID().toString()),
                goal = o.optString("goal"),
                createdAt = o.optLong("createdAt"),
                paused = o.optBoolean("paused", false),
                cancelled = o.optBoolean("cancelled", false),
                steps = list,
            )
        }
    }
}

/** Generates and persists Smart Task Plans with sensitive-step detection and safe state transitions. */
class TaskPlanner(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun createPlan(goal: String, agentName: String, stepTitles: List<String>): SmartTaskPlan {
        val sensitiveWords = listOf("delete", "remove", "send", "call", "pay", "clear", "overwrite", "format", "uninstall")
        val steps = stepTitles.mapIndexed { idx, raw ->
            val lower = raw.lowercase()
            val isSensitive = sensitiveWords.any { it in lower }
            PlanStep(
                index = idx + 1,
                title = raw,
                agentName = agentName,
                sensitive = isSensitive,
                state = if (isSensitive) PlanStepState.NEEDS_CONFIRMATION else PlanStepState.PENDING,
            )
        }
        return SmartTaskPlan(goal = goal.trim().take(200), steps = steps).also(::savePlan)
    }

    fun updateStep(planId: String, stepIndex: Int, newState: PlanStepState, note: String = ""): SmartTaskPlan? {
        val plan = allPlans().firstOrNull { it.id == planId } ?: return null
        val updated = plan.copy(
            steps = plan.steps.map { step ->
                if (step.index == stepIndex) step.copy(state = newState, note = note) else step
            },
        )
        savePlan(updated)
        return updated
    }

    fun togglePause(planId: String, pause: Boolean): SmartTaskPlan? {
        val plan = allPlans().firstOrNull { it.id == planId } ?: return null
        val updated = plan.copy(
            paused = pause,
            steps = plan.steps.map { step ->
                if (pause && step.state == PlanStepState.RUNNING) step.copy(state = PlanStepState.PAUSED)
                else if (!pause && step.state == PlanStepState.PAUSED) step.copy(state = PlanStepState.PENDING)
                else step
            },
        )
        savePlan(updated)
        return updated
    }

    fun cancelPlan(planId: String): SmartTaskPlan? {
        val plan = allPlans().firstOrNull { it.id == planId } ?: return null
        val updated = plan.copy(
            cancelled = true,
            steps = plan.steps.map { step ->
                if (step.state == PlanStepState.COMPLETED) step else step.copy(state = PlanStepState.CANCELLED)
            },
        )
        savePlan(updated)
        return updated
    }

    fun retryFailed(planId: String): SmartTaskPlan? {
        val plan = allPlans().firstOrNull { it.id == planId } ?: return null
        val updated = plan.copy(
            cancelled = false,
            paused = false,
            steps = plan.steps.map { step ->
                if (step.state == PlanStepState.FAILED || step.state == PlanStepState.CANCELLED) {
                    step.copy(state = if (step.sensitive) PlanStepState.NEEDS_CONFIRMATION else PlanStepState.PENDING, note = "Retrying safely")
                } else step
            },
        )
        savePlan(updated)
        return updated
    }

    fun savePlan(plan: SmartTaskPlan) {
        val list = allPlans().filterNot { it.id == plan.id }.toMutableList()
        list.add(0, plan)
        prefs.edit().putString(KEY_PLANS, JSONArray(list.take(MAX_PLANS).map { it.toJson() }).toString()).apply()
    }

    fun allPlans(): List<SmartTaskPlan> {
        val raw = prefs.getString(KEY_PLANS, "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let(SmartTaskPlan::fromJson)
            }
        }.getOrDefault(emptyList())
    }

    fun clear() {
        prefs.edit().remove(KEY_PLANS).apply()
    }

    companion object {
        private const val PREFS = "task_planner"
        private const val KEY_PLANS = "plans"
        private const val MAX_PLANS = 25
    }
}
