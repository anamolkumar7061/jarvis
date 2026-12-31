package com.jarvis.assistant.workflows

import android.content.Context
import com.jarvis.assistant.connectors.ConnectorSecurity
import org.json.JSONArray

class WorkflowStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    fun all(): List<ConnectorWorkflow> {
        ensureSeeded()
        val raw = prefs.getString(KEY_WORKFLOWS, "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let(ConnectorWorkflow::fromJson) }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun findById(id: String): ConnectorWorkflow? = all().firstOrNull { it.id == id }

    @Synchronized
    fun findByVoicePhrase(query: String): ConnectorWorkflow? {
        val clean = query.trim().lowercase()
        return all().firstOrNull { wf ->
            wf.enabled && wf.triggerPhrase.isNotBlank() && wf.triggerPhrase.lowercase() in clean
        }
    }

    @Synchronized
    fun save(workflow: ConnectorWorkflow): ConnectorWorkflow {
        val clean = workflow.copy(name = workflow.name.trim().take(60).ifBlank { "Untitled Workflow" })
        val list = all().toMutableList()
        val idx = list.indexOfFirst { it.id == clean.id }
        if (idx >= 0) list[idx] = clean else list.add(0, clean)
        write(list)
        return clean
    }

    @Synchronized
    fun setEnabled(id: String, enabled: Boolean) {
        write(all().map { if (it.id == id) it.copy(enabled = enabled) else it })
    }

    @Synchronized
    fun delete(id: String) {
        write(all().filterNot { it.id == id })
    }

    @Synchronized
    fun recordRun(record: WorkflowRunRecord) {
        val safe = record.copy(summary = ConnectorSecurity.redact(record.summary).take(300))
        val updated = all().map {
            if (it.id == record.workflowId) {
                it.copy(
                    lastRunAtMs = record.timestampMs,
                    lastRunStatus = if (record.success) "Success" else "Failed",
                )
            } else it
        }
        write(updated)

        val history = runHistory().toMutableList()
        history.add(0, safe)
        prefs.edit().putString(KEY_HISTORY, JSONArray(history.take(MAX_HISTORY).map { it.toJson() }).toString()).apply()
    }

    @Synchronized
    fun runHistory(): List<WorkflowRunRecord> = runCatching {
        val arr = JSONArray(prefs.getString(KEY_HISTORY, "[]") ?: "[]")
        (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let(WorkflowRunRecord::fromJson) }
    }.getOrDefault(emptyList())

    @Synchronized
    fun clearHistory() {
        prefs.edit().remove(KEY_HISTORY).apply()
    }

    private fun ensureSeeded() {
        if (!prefs.contains(KEY_WORKFLOWS)) {
            write(ConnectorWorkflow.starterTemplates())
        }
    }

    private fun write(list: List<ConnectorWorkflow>) {
        prefs.edit().putString(KEY_WORKFLOWS, JSONArray(list.map { it.toJson() }).toString()).apply()
    }

    companion object {
        private const val PREFS = "jarvis_workflows"
        private const val KEY_WORKFLOWS = "workflows_v1"
        private const val KEY_HISTORY = "workflow_history_v1"
        private const val MAX_HISTORY = 60
    }
}
