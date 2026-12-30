package com.anamol.jarvis.cursor

/**
 * Component #11 — Cursor Performance Controller.
 * Maintains a rolling 40-sample average of movement/action latency and computes adaptive
 * particle/trail budgets so the overlay stays responsive under Battery Saver or low-end devices.
 */
class CursorPerformanceController {

    private val samples = FloatArray(WINDOW_SIZE)
    private var cursor = 0
    private var count = 0

    @Volatile
    var droppedFramesHint: Int = 0
        private set

    @Synchronized
    fun recordLatencyMs(ms: Long) {
        val v = ms.coerceAtLeast(0L).toFloat()
        samples[cursor] = v
        cursor = (cursor + 1) % WINDOW_SIZE
        if (count < WINDOW_SIZE) count++
    }

    @Synchronized
    fun recordFrameTimeMs(dtMs: Long) {
        if (dtMs > 34L) droppedFramesHint++
    }

    @Synchronized
    fun averageLatencyMs(): Float {
        if (count == 0) return 0f
        var sum = 0f
        for (i in 0 until count) sum += samples[i]
        return sum / count
    }

    fun particleBudget(config: CursorConfig, mode: PerformanceMode): Int {
        val base = mode.maxParticles * config.particleDensity * config.quality.particleMultiplier
        return base.toInt().coerceIn(0, 48)
    }

    fun trailScale(config: CursorConfig, mode: PerformanceMode): Float {
        val modeMul = when (mode) {
            PerformanceMode.BATTERY_SAVER -> 0.55f
            PerformanceMode.BALANCED -> 0.85f
            PerformanceMode.PERFORMANCE -> 1.1f
        }
        return (config.trailLength * config.quality.trailMultiplier * modeMul).coerceIn(0f, 1.2f)
    }

    @Synchronized
    fun reset() {
        cursor = 0
        count = 0
        droppedFramesHint = 0
    }

    companion object {
        private const val WINDOW_SIZE = 40
    }
}
