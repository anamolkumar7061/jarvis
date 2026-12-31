package com.jarvis.assistant.perf

import android.app.ActivityManager
import android.content.Context
import android.os.Process
import android.os.SystemClock
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/** Hybrid routing execution path used by Jarvis v0.5.0. */
enum class ExecutionMode(val id: String, val label: String, val description: String) {
    HYBRID_AUTO("hybrid_auto", "Hybrid Auto", "Local Fast Path first, then Local AI, then Cloud AI if online."),
    LOCAL_FAST("local_fast", "Local Fast Only", "Offline deterministic commands and learned aliases only."),
    LOCAL_AI("local_ai", "Local AI", "Prefer on-device LLM runtime without sending commands to cloud."),
    CLOUD_AI("cloud_ai", "Cloud AI", "Prefer configured cloud provider after fast local phone actions.");

    companion object {
        fun fromId(id: String?): ExecutionMode = entries.firstOrNull { it.id == id } ?: HYBRID_AUTO
    }
}

/** Real measured latency series using a lock-protected ring buffer. Zero synthetic values. */
class LatencySeries(private val capacity: Int = 64) {
    private val samples = LongArray(capacity)
    private var head = 0
    private var count = 0
    private var lastMs = -1L

    @Synchronized
    fun record(ms: Long) {
        val clamped = ms.coerceAtLeast(0L)
        samples[head] = clamped
        head = (head + 1) % capacity
        if (count < capacity) count++
        lastMs = clamped
    }

    @Synchronized
    fun snapshot(): MetricSnapshot {
        if (count == 0) return MetricSnapshot(count = 0, lastMs = -1L, avgMs = -1.0, p95Ms = -1L, maxMs = -1L)
        val arr = LongArray(count) { i ->
            val idx = (head - count + i + capacity) % capacity
            samples[idx]
        }
        val avg = arr.average()
        arr.sort()
        val p95Idx = ((arr.size - 1) * 95) / 100
        return MetricSnapshot(
            count = count,
            lastMs = lastMs,
            avgMs = avg,
            p95Ms = arr[p95Idx],
            maxMs = arr.last(),
        )
    }

    @Synchronized
    fun clear() {
        head = 0
        count = 0
        lastMs = -1L
    }
}

data class MetricSnapshot(
    val count: Int,
    val lastMs: Long,
    val avgMs: Double,
    val p95Ms: Long,
    val maxMs: Long,
) {
    fun formatShort(): String = if (count == 0) "No samples yet"
    else String.format(Locale.US, "last %d ms · avg %.0f ms · p95 %d ms (n=%d)", lastMs, avgMs, p95Ms, count)
}

data class PerfError(
    val timestampMs: Long,
    val source: String,
    val message: String,
)

data class PerfSnapshot(
    val recognition: MetricSnapshot,
    val execution: MetricSnapshot,
    val aiResponse: MetricSnapshot,
    val voiceProcessing: MetricSnapshot,
    val modelLoad: MetricSnapshot,
    val startupMs: Long,
    val cacheHits: Long,
    val cacheMisses: Long,
    val cacheHitRatePct: Double?,
    val processCpuPct: Double?,
    val heapUsedMb: Double,
    val heapMaxMb: Double,
    val deviceRamAvailMb: Long,
    val deviceRamTotalMb: Long,
    val executionMode: ExecutionMode,
    val loadedComponents: List<String>,
    val errors: List<PerfError>,
)

/**
 * Real, lightweight runtime telemetry engine for Jarvis v0.5.0.
 * Measures actual durations (never fabricated or advertised as zero-latency) and prevents
 * repeated initialization of already-loaded components.
 */
object PerformanceEngine {
    private const val PREFS = "jarvis_perf_v05"
    private const val KEY_EXEC_MODE = "execution_mode"
    private const val MAX_ERRORS = 25

    val recognitionLatency = LatencySeries()
    val executionLatency = LatencySeries()
    val aiResponseLatency = LatencySeries()
    val voiceLatency = LatencySeries()
    val modelLoadLatency = LatencySeries()

    private val cacheHits = AtomicLong(0L)
    private val cacheMisses = AtomicLong(0L)
    private val initializedComponents = ConcurrentHashMap<String, Long>()
    private val errors = ArrayDeque<PerfError>()

    @Volatile private var startupStartElapsedMs: Long = 0L
    @Volatile private var startupDurationMs: Long = -1L
    @Volatile private var lastCpuTimeMs: Long = -1L
    @Volatile private var lastWallMs: Long = -1L
    @Volatile private var cachedMode: ExecutionMode = ExecutionMode.HYBRID_AUTO
    private val modeLoaded = AtomicBoolean(false)

    fun markStartupBegin() {
        if (startupStartElapsedMs == 0L) {
            startupStartElapsedMs = SystemClock.elapsedRealtime()
        }
    }

    fun markStartupComplete() {
        if (startupStartElapsedMs > 0L && startupDurationMs < 0L) {
            startupDurationMs = (SystemClock.elapsedRealtime() - startupStartElapsedMs).coerceAtLeast(1L)
        }
    }

    fun recordCacheHit() { cacheHits.incrementAndGet() }
    fun recordCacheMiss() { cacheMisses.incrementAndGet() }

    /**
     * Runs [initializer] at most once per process for [componentKey] to eliminate
     * redundant initialization overhead across fragments, activities, and services.
     */
    fun initOnce(componentKey: String, initializer: () -> Unit): Boolean {
        if (initializedComponents.containsKey(componentKey)) {
            recordCacheHit()
            return false
        }
        synchronized(this) {
            if (initializedComponents.containsKey(componentKey)) {
                recordCacheHit()
                return false
            }
            recordCacheMiss()
            val t0 = SystemClock.elapsedRealtime()
            initializer()
            val elapsed = (SystemClock.elapsedRealtime() - t0).coerceAtLeast(0L)
            initializedComponents[componentKey] = elapsed
            return true
        }
    }

    fun isInitialized(componentKey: String): Boolean = initializedComponents.containsKey(componentKey)

    fun markComponentUnloaded(componentKey: String) {
        initializedComponents.remove(componentKey)
    }

    fun recordError(source: String, message: String) {
        synchronized(errors) {
            errors.addFirst(PerfError(System.currentTimeMillis(), source.take(32), message.take(200)))
            while (errors.size > MAX_ERRORS) errors.removeLast()
        }
    }

    fun getExecutionMode(context: Context): ExecutionMode {
        if (!modeLoaded.get()) {
            val raw = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_EXEC_MODE, null)
            cachedMode = ExecutionMode.fromId(raw)
            modeLoaded.set(true)
        }
        return cachedMode
    }

    fun setExecutionMode(context: Context, mode: ExecutionMode) {
        cachedMode = mode
        modeLoaded.set(true)
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_EXEC_MODE, mode.id).apply()
    }

    /** Measures actual process CPU % delta across calls using Process.getElapsedCpuTime(). */
    fun sampleProcessCpuPct(): Double? {
        val nowWall = SystemClock.elapsedRealtime()
        val nowCpu = runCatching { Process.getElapsedCpuTime() }.getOrElse { return null }
        val prevWall = lastWallMs
        val prevCpu = lastCpuTimeMs
        lastWallMs = nowWall
        lastCpuTimeMs = nowCpu
        if (prevWall < 0L || prevCpu < 0L || nowWall <= prevWall) return null
        val wallDelta = (nowWall - prevWall).toDouble()
        val cpuDelta = (nowCpu - prevCpu).coerceAtLeast(0L).toDouble()
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        return ((cpuDelta / (wallDelta * cores)) * 100.0).coerceIn(0.0, 100.0)
    }

    fun snapshot(context: Context): PerfSnapshot {
        val am = context.applicationContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        if (am != null) runCatching { am.getMemoryInfo(memInfo) }

        val rt = Runtime.getRuntime()
        val heapUsedMb = (rt.totalMemory() - rt.freeMemory()) / (1024.0 * 1024.0)
        val heapMaxMb = rt.maxMemory() / (1024.0 * 1024.0)

        val hits = cacheHits.get()
        val misses = cacheMisses.get()
        val totalCache = hits + misses
        val hitRate = if (totalCache > 0L) (hits.toDouble() * 100.0 / totalCache) else null

        val errList = synchronized(errors) { errors.toList() }
        val loaded = initializedComponents.entries.map { "${it.key} (${it.value} ms)" }.sorted()

        return PerfSnapshot(
            recognition = recognitionLatency.snapshot(),
            execution = executionLatency.snapshot(),
            aiResponse = aiResponseLatency.snapshot(),
            voiceProcessing = voiceLatency.snapshot(),
            modelLoad = modelLoadLatency.snapshot(),
            startupMs = startupDurationMs,
            cacheHits = hits,
            cacheMisses = misses,
            cacheHitRatePct = hitRate,
            processCpuPct = sampleProcessCpuPct(),
            heapUsedMb = heapUsedMb,
            heapMaxMb = heapMaxMb,
            deviceRamAvailMb = memInfo.availMem / (1024L * 1024L),
            deviceRamTotalMb = memInfo.totalMem / (1024L * 1024L),
            executionMode = getExecutionMode(context),
            loadedComponents = loaded,
            errors = errList,
        )
    }

    fun resetMetrics() {
        recognitionLatency.clear()
        executionLatency.clear()
        aiResponseLatency.clear()
        voiceLatency.clear()
        modelLoadLatency.clear()
        cacheHits.set(0L)
        cacheMisses.set(0L)
        synchronized(errors) { errors.clear() }
    }
}
