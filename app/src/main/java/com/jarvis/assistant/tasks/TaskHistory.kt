package com.jarvis.assistant.tasks

import android.content.Context
import android.util.Log
import com.jarvis.assistant.Settings
import com.jarvis.assistant.memory.MemoryStore
import java.util.concurrent.Executors

/** Queues history writes in execution order, including when a new service replaces an old one. */
class TaskHistory(context: Context) {
    private val store = MemoryStore.get(context)
    private val settings = Settings(context)
    // Service task IDs restart at zero. Only this service's writer resolves them to database IDs.
    private val rows = mutableMapOf<Int, Long>()
    private val startedAt = mutableMapOf<Int, Long>()
    private val models = mutableMapOf<Int, String>()

    fun start(id: Int, title: String, forContext: Boolean) {
        if (settings.rememberTasks) write {
            if (settings.rememberTasks) store.startTask(title, forContext)?.let {
                rows[id] = it
                startedAt[id] = System.currentTimeMillis()
            }
        }
    }

    fun setModel(id: Int, modelName: String?) {
        if (!modelName.isNullOrBlank()) write { models[id] = modelName }
    }

    fun step(id: Int, label: String) = write {
        val row = rows[id] ?: return@write
        if (settings.rememberTasks) store.appendStep(row, label)
        else {
            rows.remove(id); startedAt.remove(id); models.remove(id)
            store.delete(MemoryStore.Kind.TASK, row)
        }
    }

    fun finish(id: Int, state: String, modelName: String? = null, errorText: String? = null) = write {
        val row = rows.remove(id) ?: return@write
        val start = startedAt.remove(id)
        val model = modelName ?: models.remove(id)
        val duration = start?.let { (System.currentTimeMillis() - it).coerceAtLeast(0L) }
        closeRow(row, state, model, duration, errorText)
    }

    fun interruptAll() = write {
        rows.forEach { (id, row) ->
            val start = startedAt.remove(id)
            val model = models.remove(id)
            val duration = start?.let { (System.currentTimeMillis() - it).coerceAtLeast(0L) }
            closeRow(row, "Interrupted", model, duration, null)
        }
        rows.clear()
        startedAt.clear()
        models.clear()
    }

    private fun closeRow(row: Long, state: String, modelName: String?, durationMs: Long?, errorText: String?) {
        if (settings.rememberTasks) store.finishTask(row, state, modelName, durationMs, errorText)
        else store.delete(MemoryStore.Kind.TASK, row)
    }

    private fun write(block: () -> Unit) {
        io.execute { runCatching(block).onFailure { Log.w("TaskHistory", "Could not record task history", it) } }
    }

    companion object {
        private val io = Executors.newSingleThreadExecutor { Thread(it, "jarvis-history") }
    }
}
