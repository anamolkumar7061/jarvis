package com.jarvis.assistant.hud

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.sqrt

/**
 * Accelerometer double-shake detector for SHAKE listening mode.
 * Keeps microphone completely OFF while idle and invokes [onDoubleShake] when two sharp
 * shake peaks occur within [DOUBLE_SHAKE_WINDOW_MS].
 */
class ShakeDetector(
    context: Context,
    private val onDoubleShake: () -> Unit,
) : SensorEventListener {

    private val sensorManager = context.applicationContext.getSystemService(SensorManager::class.java)
    private val accelerometer: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private var registered = false
    private var lastPeakMs = -DOUBLE_SHAKE_WINDOW_MS
    private var lastTriggerMs = -COOLDOWN_MS
    private var peakCount = 0

    val isAvailable: Boolean get() = accelerometer != null

    fun start(): Boolean {
        if (registered || accelerometer == null || sensorManager == null) return registered
        registered = sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_UI)
        return registered
    }

    fun stop() {
        if (!registered || sensorManager == null) return
        sensorManager.unregisterListener(this)
        registered = false
        peakCount = 0
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type != Sensor.TYPE_ACCELEROMETER) return
        val x = event.values.getOrNull(0) ?: return
        val y = event.values.getOrNull(1) ?: return
        val z = event.values.getOrNull(2) ?: return
        val gForce = sqrt((x * x + y * y + z * z).toDouble()) / SensorManager.GRAVITY_EARTH
        val now = System.currentTimeMillis()
        if (processSample(gForce, now)) {
            onDoubleShake()
        }
    }

    /** Pure logic exposed for JVM unit testing. Returns true on a valid double-shake event. */
    fun processSample(gForce: Double, nowMs: Long): Boolean {
        if (gForce < SHAKE_G_THRESHOLD) return false
        if (nowMs - lastTriggerMs < COOLDOWN_MS) return false
        if (nowMs - lastPeakMs < MIN_PEAK_GAP_MS) return false
        if (nowMs - lastPeakMs > DOUBLE_SHAKE_WINDOW_MS) {
            peakCount = 0
        }
        lastPeakMs = nowMs
        peakCount++
        if (peakCount >= 2) {
            peakCount = 0
            lastTriggerMs = nowMs
            return true
        }
        return false
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    companion object {
        const val SHAKE_G_THRESHOLD = 2.35
        const val MIN_PEAK_GAP_MS = 180L
        const val DOUBLE_SHAKE_WINDOW_MS = 1_200L
        const val COOLDOWN_MS = 2_500L
    }
}
