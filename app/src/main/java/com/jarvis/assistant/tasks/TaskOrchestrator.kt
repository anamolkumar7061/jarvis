package com.jarvis.assistant.tasks

import com.jarvis.assistant.brain.RoutingPath
import com.jarvis.assistant.cursor.CursorActionState
import com.jarvis.assistant.cursor.CursorConfig
import com.jarvis.assistant.cursor.CursorTaskDescriptor
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.locks.ReentrantLock

enum class OrchestratedStatus(val label: String) {
    QUEUED("Queued"),
    WAITING_CONFIRMATION("Needs Approval"),
    RUNNING("Running"),
    PAUSED("Paused"),
    COMPLETED("Completed"),
    FAILED("Failed"),
    CANCELLED("Cancelled"),
}

data class OrchestratedTask(
    val taskId: String,
    val instruction: String,
    val executionPath: RoutingPath,
    val assignedAgent: String,
    val assignedCursorId: String,
    val cursorColorHex: String,
    val requiresUiLock: Boolean,
    val sensitive: Boolean,
    @Volatile var status: OrchestratedStatus = OrchestratedStatus.QUEUED,
    @Volatile var startTimeMs: Long = 0L,
    @Volatile var endTimeMs: Long = 0L,
    @Volatile var progressPct: Int = 0,
    @Volatile var result: String = "",
    @Volatile var errorDetails: String = "",
    @Volatile var targetXNorm: Float = 0.5f,
    @Volatile var targetYNorm: Float = 0.45f,
) {
    val durationMs: Long
        get() = when {
            startTimeMs == 0L -> 0L
            endTimeMs > 0L -> (endTimeMs - startTimeMs).coerceAtLeast(0L)
            else -> (System.currentTimeMillis() - startTimeMs).coerceAtLeast(0L)
        }
}

/**
 * Central Smart Task Orchestrator (v0.5.0).
 * - Assigns Task ID, execution path, agent, and dedicated non-red cursor color.
 * - Executes genuinely independent non-UI tasks in parallel while enforcing strict mutual
 *   exclusion on UI/screen-control tasks so they never conflict.
 * - Deduplicates identical in-flight instructions.
 * - Supports cancel, retry, sensitive-action confirmation gating, and live cursor descriptors.
 */
object TaskOrchestrator {

    private const val MAX_TASKS = 80
    private val seq = AtomicInteger(100)
    private val uiMutex = ReentrantLock(true)
    private val tasks = ArrayList<OrchestratedTask>()
    private val futures = HashMap<String, Future<*>>()
    private val runners = HashMap<String, () -> String>()
    private val executor: ExecutorService = Executors.newCachedThreadPool { r ->
        Thread(r, "jarvis-orchestrator").apply { isDaemon = true }
    }

    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    @Volatile var cursorListener: ((List<CursorTaskDescriptor>) -> Unit)? = null

    fun addListener(listener: () -> Unit) { listeners.addIfAbsent(listener) }
    fun removeListener(listener: () -> Unit) { listeners.remove(listener) }

    @Synchronized
    fun snapshot(): List<OrchestratedTask> = tasks.toList().reversed()

    @Synchronized
    fun activeCursorDescriptors(): List<CursorTaskDescriptor> {
        val active = tasks.filter {
            it.status == OrchestratedStatus.RUNNING ||
                it.status == OrchestratedStatus.QUEUED ||
                it.status == OrchestratedStatus.PAUSED
        }
        return active.mapIndexed { idx, t ->
            val st = when (t.status) {
                OrchestratedStatus.RUNNING -> if (t.requiresUiLock) CursorActionState.CLICKING else CursorActionState.PROCESSING
                OrchestratedStatus.PAUSED -> CursorActionState.WAITING
                else -> CursorActionState.WAITING
            }
            val shape = com.jarvis.assistant.cursor.CursorShape.entries[
                idx % com.jarvis.assistant.cursor.CursorShape.entries.size.coerceAtLeast(1)
            ]
            CursorTaskDescriptor(
                cursorId = t.assignedCursorId,
                colorHex = t.cursorColorHex,
                label = "${t.assignedAgent}: ${t.instruction.take(18)}",
                taskId = t.taskId,
                status = st,
                targetXNorm = t.targetXNorm,
                targetYNorm = t.targetYNorm,
                progressPct = t.progressPct,
                isPrimary = idx == 0 && t.requiresUiLock,
                shape = if (t.requiresUiLock) com.jarvis.assistant.cursor.CursorShape.CLASSIC_POINTER else shape,
                agentName = t.assignedAgent,
                priority = if (t.requiresUiLock) 2 else 1,
            )
        }
    }

    /** Registers a task externally (e.g., from JarvisService) without launching a new thread. */
    @Synchronized
    fun registerExternal(
        instruction: String,
        executionPath: RoutingPath,
        assignedAgent: String,
        requiresUiLock: Boolean,
        sensitive: Boolean = false,
    ): OrchestratedTask {
        val slot = nextCursorSlot()
        val id = "T-${seq.incrementAndGet()}"
        val task = OrchestratedTask(
            taskId = id,
            instruction = instruction.trim(),
            executionPath = executionPath,
            assignedAgent = assignedAgent,
            assignedCursorId = "cursor-$slot",
            cursorColorHex = CursorConfig.MULTI_CURSOR_PALETTE[slot % CursorConfig.MULTI_CURSOR_PALETTE.size],
            requiresUiLock = requiresUiLock,
            sensitive = sensitive,
            status = OrchestratedStatus.RUNNING,
            startTimeMs = System.currentTimeMillis(),
            targetXNorm = slotTargetX(slot),
            targetYNorm = slotTargetY(slot),
        )
        addTask(task)
        notifyChanged()
        return task
    }

    @Synchronized
    fun completeExternal(taskId: String, success: Boolean, result: String, error: String = "") {
        val t = tasks.firstOrNull { it.taskId == taskId } ?: return
        if (t.status == OrchestratedStatus.CANCELLED) return
        t.endTimeMs = System.currentTimeMillis()
        t.progressPct = if (success) 100 else t.progressPct
        t.status = if (success) OrchestratedStatus.COMPLETED else OrchestratedStatus.FAILED
        t.result = result.take(260)
        t.errorDetails = error.take(260)
        notifyChanged()
    }

    /**
     * Submits a task for real execution. Rejects duplicates of identical already-running work.
     * Sensitive tasks stay in [OrchestratedStatus.WAITING_CONFIRMATION] until [approveAndRun].
     */
    @Synchronized
    fun submit(
        instruction: String,
        executionPath: RoutingPath,
        assignedAgent: String,
        requiresUiLock: Boolean = false,
        sensitive: Boolean = false,
        work: () -> String,
    ): OrchestratedTask {
        val norm = normalize(instruction)
        tasks.firstOrNull {
            normalize(it.instruction) == norm &&
                (it.status == OrchestratedStatus.RUNNING || it.status == OrchestratedStatus.QUEUED)
        }?.let { existing ->
            return existing
        }

        val slot = nextCursorSlot()
        val id = "T-${seq.incrementAndGet()}"
        val task = OrchestratedTask(
            taskId = id,
            instruction = instruction.trim(),
            executionPath = executionPath,
            assignedAgent = assignedAgent,
            assignedCursorId = "cursor-$slot",
            cursorColorHex = CursorConfig.MULTI_CURSOR_PALETTE[slot % CursorConfig.MULTI_CURSOR_PALETTE.size],
            requiresUiLock = requiresUiLock,
            sensitive = sensitive,
            status = if (sensitive) OrchestratedStatus.WAITING_CONFIRMATION else OrchestratedStatus.QUEUED,
            targetXNorm = slotTargetX(slot),
            targetYNorm = slotTargetY(slot),
        )
        addTask(task)
        runners[id] = work
        if (!sensitive) dispatch(task, work)
        notifyChanged()
        return task
    }

    @Synchronized
    fun approveAndRun(taskId: String): Boolean {
        val t = tasks.firstOrNull { it.taskId == taskId } ?: return false
        if (t.status != OrchestratedStatus.WAITING_CONFIRMATION) return false
        val work = runners[taskId] ?: return false
        t.status = OrchestratedStatus.QUEUED
        dispatch(t, work)
        notifyChanged()
        return true
    }

    @Synchronized
    fun cancel(taskId: String): Boolean {
        val t = tasks.firstOrNull { it.taskId == taskId } ?: return false
        if (t.status == OrchestratedStatus.COMPLETED || t.status == OrchestratedStatus.FAILED || t.status == OrchestratedStatus.CANCELLED) {
            return false
        }
        futures.remove(taskId)?.cancel(true)
        t.status = OrchestratedStatus.CANCELLED
        t.endTimeMs = System.currentTimeMillis()
        t.result = "Cancelled by user."
        notifyChanged()
        return true
    }

    @Synchronized
    fun pause(taskId: String): Boolean {
        val t = tasks.firstOrNull { it.taskId == taskId } ?: return false
        if (t.status != OrchestratedStatus.RUNNING && t.status != OrchestratedStatus.QUEUED) return false
        t.status = OrchestratedStatus.PAUSED
        notifyChanged()
        return true
    }

    @Synchronized
    fun resume(taskId: String): Boolean {
        val t = tasks.firstOrNull { it.taskId == taskId } ?: return false
        if (t.status != OrchestratedStatus.PAUSED) return false
        t.status = OrchestratedStatus.RUNNING
        notifyChanged()
        return true
    }

    @Synchronized
    fun handoff(taskId: String, nextAgent: String, nextColorHex: String? = null): Boolean {
        val t = tasks.firstOrNull { it.taskId == taskId } ?: return false
        val idx = tasks.indexOf(t)
        tasks[idx] = t.copy(
            assignedAgent = nextAgent,
            cursorColorHex = nextColorHex ?: t.cursorColorHex,
        )
        notifyChanged()
        return true
    }

    @Synchronized
    fun emergencyStopAll(): Int {
        var count = 0
        tasks.forEach { t ->
            if (t.status == OrchestratedStatus.RUNNING ||
                t.status == OrchestratedStatus.QUEUED ||
                t.status == OrchestratedStatus.PAUSED ||
                t.status == OrchestratedStatus.WAITING_CONFIRMATION
            ) {
                futures.remove(t.taskId)?.cancel(true)
                t.status = OrchestratedStatus.CANCELLED
                t.endTimeMs = System.currentTimeMillis()
                t.result = "Stopped via Emergency Stop All"
                count++
            }
        }
        notifyChanged()
        return count
    }

    @Synchronized
    fun retry(taskId: String): Boolean {
        val t = tasks.firstOrNull { it.taskId == taskId } ?: return false
        val work = runners[taskId] ?: return false
        if (t.status != OrchestratedStatus.FAILED && t.status != OrchestratedStatus.CANCELLED) return false
        t.status = OrchestratedStatus.QUEUED
        t.errorDetails = ""
        t.result = ""
        t.progressPct = 0
        t.startTimeMs = 0L
        t.endTimeMs = 0L
        dispatch(t, work)
        notifyChanged()
        return true
    }

    @Synchronized
    fun clearFinished() {
        val removedIds = tasks.filter {
            it.status == OrchestratedStatus.COMPLETED ||
                it.status == OrchestratedStatus.FAILED ||
                it.status == OrchestratedStatus.CANCELLED
        }.map { it.taskId }.toSet()
        tasks.removeAll { it.taskId in removedIds }
        removedIds.forEach {
            futures.remove(it)
            runners.remove(it)
        }
        notifyChanged()
    }

    @Synchronized
    internal fun resetForTest() {
        futures.values.forEach { it.cancel(true) }
        futures.clear()
        runners.clear()
        tasks.clear()
    }

    private fun dispatch(task: OrchestratedTask, work: () -> String) {
        val fut = executor.submit {
            if (task.requiresUiLock) uiMutex.lock()
            try {
                synchronized(this) {
                    if (task.status == OrchestratedStatus.CANCELLED) return@submit
                    task.status = OrchestratedStatus.RUNNING
                    task.startTimeMs = System.currentTimeMillis()
                    task.progressPct = 20
                }
                notifyChanged()
                val out = work()
                synchronized(this) {
                    if (task.status == OrchestratedStatus.CANCELLED) return@submit
                    task.status = OrchestratedStatus.COMPLETED
                    task.progressPct = 100
                    task.endTimeMs = System.currentTimeMillis()
                    task.result = out.take(300)
                }
            } catch (ie: InterruptedException) {
                Thread.currentThread().interrupt()
                synchronized(this) {
                    if (task.status != OrchestratedStatus.CANCELLED) {
                        task.status = OrchestratedStatus.CANCELLED
                        task.endTimeMs = System.currentTimeMillis()
                    }
                }
            } catch (t: Throwable) {
                synchronized(this) {
                    if (task.status != OrchestratedStatus.CANCELLED) {
                        task.status = OrchestratedStatus.FAILED
                        task.endTimeMs = System.currentTimeMillis()
                        task.errorDetails = (t.message ?: t.javaClass.simpleName).take(260)
                    }
                }
            } finally {
                if (task.requiresUiLock) uiMutex.unlock()
                synchronized(this) { futures.remove(task.taskId) }
                notifyChanged()
            }
        }
        futures[task.taskId] = fut
    }

    private fun addTask(t: OrchestratedTask) {
        tasks.add(t)
        while (tasks.size > MAX_TASKS) {
            val old = tasks.removeAt(0)
            runners.remove(old.taskId)
        }
    }

    private fun nextCursorSlot(): Int {
        val used = tasks
            .filter { it.status == OrchestratedStatus.RUNNING || it.status == OrchestratedStatus.QUEUED }
            .mapNotNull { it.assignedCursorId.substringAfter('-', "").toIntOrNull() }
            .toSet()
        for (i in 0 until CursorConfig.MULTI_CURSOR_PALETTE.size) {
            if (i !in used) return i
        }
        return tasks.size % CursorConfig.MULTI_CURSOR_PALETTE.size
    }

    private fun slotTargetX(slot: Int): Float = when (slot % 5) {
        0 -> 0.50f
        1 -> 0.25f
        2 -> 0.75f
        3 -> 0.30f
        else -> 0.70f
    }

    private fun slotTargetY(slot: Int): Float = when (slot % 5) {
        0 -> 0.44f
        1 -> 0.30f
        2 -> 0.30f
        3 -> 0.66f
        else -> 0.66f
    }

    private fun normalize(s: String): String =
        s.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

    private fun notifyChanged() {
        val descriptors = activeCursorDescriptors()
        cursorListener?.invoke(descriptors)
        listeners.forEach { runCatching { it() } }
    }
}
