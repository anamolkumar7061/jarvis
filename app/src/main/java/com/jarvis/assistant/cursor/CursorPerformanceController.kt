package com.jarvis.assistant.cursor

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import java.util.concurrent.Executor

enum class DeviceThermalLevel(val severity: Int, val label: String) {
    NONE(0, "Normal"),
    LIGHT(1, "Warm"),
    MODERATE(2, "Moderate"),
    SEVERE(3, "Hot"),
    CRITICAL(4, "Critical"),
}

data class DevicePowerSnapshot(
    val batteryPercent: Int = -1,
    val isCharging: Boolean = false,
    val isPowerSaveMode: Boolean = false,
    val thermalLevel: DeviceThermalLevel = DeviceThermalLevel.NONE,
    val lastUpdatedMs: Long = 0L,
) {
    val shouldThrottleEffects: Boolean
        get() = isPowerSaveMode ||
            thermalLevel.severity >= DeviceThermalLevel.MODERATE.severity ||
            (batteryPercent in 1..20 && !isCharging)

    val shouldDisableParticles: Boolean
        get() = thermalLevel.severity >= DeviceThermalLevel.SEVERE.severity ||
            (batteryPercent in 1..10 && !isCharging)
}

/**
 * Component #11 — Cursor Performance Controller (upgraded with event-driven Battery & Thermal Intelligence).
 * Maintains a rolling 40-sample average of movement/action latency and computes adaptive
 * particle/trail budgets from Android BatteryManager, PowerManager thermal status (API 29+),
 * and Power Save Mode with zero continuous polling.
 */
class CursorPerformanceController {

    private val samples = FloatArray(WINDOW_SIZE)
    private var cursor = 0
    private var count = 0

    @Volatile
    var droppedFramesHint: Int = 0
        private set

    @Volatile
    var powerSnapshot: DevicePowerSnapshot = DevicePowerSnapshot()
        private set

    private var batteryReceiver: BroadcastReceiver? = null
    private var thermalListener: Any? = null
    private var registeredContext: Context? = null

    /** Registers event-driven battery, power-save, and thermal listeners (no background polling loop). */
    fun attachDeviceMonitoring(context: Context) {
        val app = context.applicationContext
        if (registeredContext != null) return
        registeredContext = app
        refreshPowerSnapshot(app)

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val target = ctx ?: app
                when (intent?.action) {
                    Intent.ACTION_BATTERY_CHANGED -> {
                        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
                        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else powerSnapshot.batteryPercent
                        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                            status == BatteryManager.BATTERY_STATUS_FULL
                        powerSnapshot = powerSnapshot.copy(
                            batteryPercent = pct,
                            isCharging = charging,
                            lastUpdatedMs = System.currentTimeMillis(),
                        )
                    }
                    PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> refreshPowerSnapshot(target)
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        }
        runCatching {
            ContextCompat.registerReceiver(app, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            batteryReceiver = receiver
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val pm = app.getSystemService(PowerManager::class.java)
            if (pm != null) {
                val listener = PowerManager.OnThermalStatusChangedListener { status ->
                    powerSnapshot = powerSnapshot.copy(
                        thermalLevel = mapThermalStatus(status),
                        lastUpdatedMs = System.currentTimeMillis(),
                    )
                }
                val executor = Executor { cmd -> cmd.run() }
                runCatching {
                    pm.addThermalStatusListener(executor, listener)
                    thermalListener = listener
                }
            }
        }
    }

    fun detachDeviceMonitoring() {
        val app = registeredContext ?: return
        batteryReceiver?.let { runCatching { app.unregisterReceiver(it) } }
        batteryReceiver = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val pm = app.getSystemService(PowerManager::class.java)
            val listener = thermalListener as? PowerManager.OnThermalStatusChangedListener
            if (pm != null && listener != null) {
                runCatching { pm.removeThermalStatusListener(listener) }
            }
        }
        thermalListener = null
        registeredContext = null
    }

    fun refreshPowerSnapshot(context: Context): DevicePowerSnapshot {
        val pm = context.getSystemService(PowerManager::class.java)
        val bm = context.getSystemService(BatteryManager::class.java)
        val pct = runCatching {
            bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        }.getOrDefault(-1).let { if (it in 0..100) it else -1 }
        val charging = runCatching { bm?.isCharging ?: false }.getOrDefault(false)
        val saveMode = runCatching { pm?.isPowerSaveMode ?: false }.getOrDefault(false)
        val thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && pm != null) {
            mapThermalStatus(runCatching { pm.currentThermalStatus }.getOrDefault(PowerManager.THERMAL_STATUS_NONE))
        } else {
            DeviceThermalLevel.NONE
        }
        return DevicePowerSnapshot(
            batteryPercent = pct,
            isCharging = charging,
            isPowerSaveMode = saveMode,
            thermalLevel = thermal,
            lastUpdatedMs = System.currentTimeMillis(),
        ).also { powerSnapshot = it }
    }

    /** Steps down requested mode automatically under thermal pressure, low battery, or Power Save Mode. */
    fun effectiveMode(requested: PerformanceMode, snapshot: DevicePowerSnapshot = powerSnapshot): PerformanceMode = when {
        snapshot.shouldDisableParticles -> PerformanceMode.BATTERY_SAVER
        snapshot.isPowerSaveMode -> PerformanceMode.BATTERY_SAVER
        snapshot.shouldThrottleEffects && requested == PerformanceMode.PERFORMANCE -> PerformanceMode.BALANCED
        else -> requested
    }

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
        val snap = powerSnapshot
        if (snap.shouldDisableParticles) return 0
        val eff = effectiveMode(mode, snap)
        val thermalScale = if (snap.shouldThrottleEffects) 0.5f else 1.0f
        val base = eff.maxParticles * config.particleDensity * config.quality.particleMultiplier * thermalScale
        return base.toInt().coerceIn(0, 48)
    }

    fun trailScale(config: CursorConfig, mode: PerformanceMode): Float {
        val eff = effectiveMode(mode, powerSnapshot)
        val modeMul = when (eff) {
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

        fun mapThermalStatus(status: Int): DeviceThermalLevel = when {
            status >= 4 -> DeviceThermalLevel.CRITICAL
            status >= 3 -> DeviceThermalLevel.SEVERE
            status >= 2 -> DeviceThermalLevel.MODERATE
            status >= 1 -> DeviceThermalLevel.LIGHT
            else -> DeviceThermalLevel.NONE
        }
    }
}
