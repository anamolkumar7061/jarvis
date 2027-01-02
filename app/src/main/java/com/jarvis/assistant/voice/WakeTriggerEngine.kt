package com.jarvis.assistant.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import org.json.JSONArray
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sqrt

/**
 * Config & persistence for multi-modal Jarvis wake triggers:
 * Clap, Double-Clap, Whistle, Shake, Hey Jarvis, and custom voice phrases.
 */
data class WakeTriggerConfig(
    val clapEnabled: Boolean = true,
    val doubleClapOnly: Boolean = true,
    val clapSensitivity: Float = 0.6f,      // 0..1
    val whistleEnabled: Boolean = true,
    val whistleSensitivity: Float = 0.6f,   // 0..1
    val shakeEnabled: Boolean = true,
    val shakeSensitivity: Float = 0.6f,     // 0..1
    val alwaysOn24x7: Boolean = true,
    val customPhrases: List<String> = emptyList(),
)

object WakeTriggerStore {
    private const val PREFS = "jarvis_wake_triggers"
    private const val K_CLAP = "clap_enabled"
    private const val K_DOUBLE_CLAP = "double_clap"
    private const val K_CLAP_SENS = "clap_sens"
    private const val K_WHISTLE = "whistle_enabled"
    private const val K_WHISTLE_SENS = "whistle_sens"
    private const val K_SHAKE = "shake_enabled"
    private const val K_SHAKE_SENS = "shake_sens"
    private const val K_ALWAYS_ON = "always_on_24x7"
    private const val K_PHRASES = "custom_phrases_json"

    fun load(context: Context): WakeTriggerConfig {
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val phrases = runCatching {
            val arr = JSONArray(p.getString(K_PHRASES, "[]") ?: "[]")
            (0 until arr.length()).mapNotNull { arr.optString(it).trim().takeIf(String::isNotEmpty) }
        }.getOrDefault(emptyList())
        return WakeTriggerConfig(
            clapEnabled = p.getBoolean(K_CLAP, true),
            doubleClapOnly = p.getBoolean(K_DOUBLE_CLAP, true),
            clapSensitivity = p.getFloat(K_CLAP_SENS, 0.6f).coerceIn(0.1f, 1f),
            whistleEnabled = p.getBoolean(K_WHISTLE, true),
            whistleSensitivity = p.getFloat(K_WHISTLE_SENS, 0.6f).coerceIn(0.1f, 1f),
            shakeEnabled = p.getBoolean(K_SHAKE, true),
            shakeSensitivity = p.getFloat(K_SHAKE_SENS, 0.6f).coerceIn(0.1f, 1f),
            alwaysOn24x7 = p.getBoolean(K_ALWAYS_ON, true),
            customPhrases = phrases,
        )
    }

    fun save(context: Context, config: WakeTriggerConfig) {
        val arr = JSONArray()
        config.customPhrases.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(20).forEach { arr.put(it) }
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(K_CLAP, config.clapEnabled)
            .putBoolean(K_DOUBLE_CLAP, config.doubleClapOnly)
            .putFloat(K_CLAP_SENS, config.clapSensitivity.coerceIn(0.1f, 1f))
            .putBoolean(K_WHISTLE, config.whistleEnabled)
            .putFloat(K_WHISTLE_SENS, config.whistleSensitivity.coerceIn(0.1f, 1f))
            .putBoolean(K_SHAKE, config.shakeEnabled)
            .putFloat(K_SHAKE_SENS, config.shakeSensitivity.coerceIn(0.1f, 1f))
            .putBoolean(K_ALWAYS_ON, config.alwaysOn24x7)
            .putString(K_PHRASES, arr.toString())
            .apply()
    }
}

enum class WakeTriggerSource(val labelEn: String, val labelHi: String) {
    CLAP("Clap", "ताली (Clap)"),
    WHISTLE("Whistle", "सीटी (Whistle)"),
    SHAKE("Shake", "शेक (Shake)"),
    VOICE("Voice Phrase", "वॉयस कमांड"),
}

/**
 * Real on-device sensor & audio wake engine:
 * - Shake detection via SensorManager TYPE_ACCELEROMETER.
 * - Clap & Whistle detection via 16kHz PCM AudioRecord (transient spike + Goertzel tonal ratio).
 * Never mocks triggers; safely yields mic when paused or unavailable.
 */
class WakeTriggerEngine(
    private val context: Context,
    private val onWake: (WakeTriggerSource) -> Unit,
) : SensorEventListener {

    @Volatile private var config = WakeTriggerStore.load(context)
    @Volatile private var running = false
    @Volatile private var audioPaused = false
    @Volatile private var lastTriggerMs = 0L
    @Volatile private var lastClapMs = 0L
    @Volatile private var lastShakeHitMs = 0L
    @Volatile private var shakeCount = 0
    @Volatile private var lastAudioError: String? = null

    private var sensorManager: SensorManager? = null
    private var audioThread: Thread? = null

    @Volatile var audioListeningActive: Boolean = false
        private set
    @Volatile var shakeListeningActive: Boolean = false
        private set
    @Volatile var lastLivePeak: Float = 0f
        private set
    @Volatile var lastWhistleRatio: Float = 0f
        private set

    fun start() {
        config = WakeTriggerStore.load(context)
        if (running) {
            refreshSensors()
            return
        }
        running = true
        refreshSensors()
        startAudioLoopIfNeeded()
    }

    fun reloadConfig() {
        config = WakeTriggerStore.load(context)
        if (!running) return
        refreshSensors()
        if (config.clapEnabled || config.whistleEnabled) {
            startAudioLoopIfNeeded()
        } else {
            stopAudioLoop()
        }
    }

    fun setAudioPaused(paused: Boolean) {
        audioPaused = paused
    }

    fun stop() {
        running = false
        stopSensors()
        stopAudioLoop()
    }

    fun diagnostics(): String = buildString {
        append("shake=")
        append(if (shakeListeningActive) "ON" else "OFF")
        append(" · audio=")
        append(if (audioListeningActive) "ON" else if (audioPaused) "PAUSED" else "OFF")
        if (!lastAudioError.isNullOrBlank()) append(" ($lastAudioError)")
    }

    private fun refreshSensors() {
        if (!config.shakeEnabled) {
            stopSensors()
            return
        }
        if (shakeListeningActive) return
        val sm = context.getSystemService(SensorManager::class.java) ?: return
        val accel = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        sensorManager = sm
        shakeListeningActive = sm.registerListener(this, accel, SensorManager.SENSOR_DELAY_GAME)
    }

    private fun stopSensors() {
        runCatching { sensorManager?.unregisterListener(this) }
        shakeListeningActive = false
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (!running || !config.shakeEnabled || event?.sensor?.type != Sensor.TYPE_ACCELEROMETER) return
        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]
        val gForce = sqrt(x * x + y * y + z * z) / SensorManager.GRAVITY_EARTH
        // Higher sensitivity => lower threshold (1.85G at 1.0, 2.85G at 0.1)
        val threshold = 2.95f - (config.shakeSensitivity * 1.10f)
        if (gForce < threshold) return

        val now = SystemClock.elapsedRealtime()
        if (now - lastShakeHitMs < 240L) return
        if (now - lastShakeHitMs > 1200L) shakeCount = 0
        lastShakeHitMs = now
        shakeCount++
        if (shakeCount >= 2) {
            shakeCount = 0
            fire(WakeTriggerSource.SHAKE)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun startAudioLoopIfNeeded() {
        if (audioThread?.isAlive == true) return
        if (!config.clapEnabled && !config.whistleEnabled) return
        val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            lastAudioError = "RECORD_AUDIO missing"
            audioListeningActive = false
            return
        }
        lastAudioError = null
        audioThread = Thread({ runAudioLoop() }, "jarvis-wake-triggers").apply {
            isDaemon = true
            start()
        }
    }

    private fun stopAudioLoop() {
        val t = audioThread
        audioThread = null
        t?.interrupt()
        audioListeningActive = false
    }

    private fun runAudioLoop() {
        val sampleRate = 16000
        val frameSize = 512 // 32 ms frames
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuf <= 0) {
            lastAudioError = "Unsupported audio rate"
            return
        }

        var recorder: AudioRecord? = null
        try {
            recorder = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuf, frameSize * 4),
            )
            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                lastAudioError = "Mic init failed"
                return
            }
            recorder.startRecording()
            audioListeningActive = true

            val buf = ShortArray(frameSize)
            var ambientRms = 0.015f
            var prevRms = 0f
            var whistleFrames = 0

            // Goertzel probe frequencies spanning classic human whistle band (1.35kHz – 3.1kHz)
            val probeFreqs = floatArrayOf(1350f, 1650f, 1950f, 2250f, 2550f, 2850f, 3150f)

            while (running && !Thread.currentThread().isInterrupted && (config.clapEnabled || config.whistleEnabled)) {
                if (audioPaused) {
                    whistleFrames = 0
                    Thread.sleep(120L)
                    continue
                }
                val read = recorder.read(buf, 0, frameSize)
                if (read <= 0) {
                    Thread.sleep(20L)
                    continue
                }

                var sumSq = 0.0
                var peak = 0
                for (i in 0 until read) {
                    val v = buf[i].toInt()
                    val a = abs(v)
                    if (a > peak) peak = a
                    sumSq += v.toDouble() * v.toDouble()
                }
                val rms = sqrt(sumSq / read).toFloat() / 32768f
                val peakNorm = peak / 32768f
                lastLivePeak = peakNorm

                // 1) Clap Detection: sharp transient impulse well above adaptive ambient noise floor
                if (config.clapEnabled) {
                    val clapThresh = (0.62f - config.clapSensitivity * 0.36f).coerceIn(0.22f, 0.58f)
                    val jumpOk = rms > maxOf(ambientRms * 4.5f, 0.055f) && (rms - prevRms) > 0.04f
                    if (peakNorm >= clapThresh && jumpOk) {
                        val now = SystemClock.elapsedRealtime()
                        if (config.doubleClapOnly) {
                            if (now - lastClapMs in 170L..900L) {
                                lastClapMs = 0L
                                fire(WakeTriggerSource.CLAP)
                            } else {
                                lastClapMs = now
                            }
                        } else {
                            fire(WakeTriggerSource.CLAP)
                        }
                    }
                }

                // 2) Whistle Detection: sustained narrowband tonal energy across 1.35–3.15 kHz
                if (config.whistleEnabled && rms > 0.022f) {
                    var maxPower = 0.0
                    for (f in probeFreqs) {
                        val p = goertzelPower(buf, read, f, sampleRate)
                        if (p > maxPower) maxPower = p
                    }
                    val tonalRatio = (maxPower / (sumSq * read * 0.08 + 1e-6)).toFloat().coerceIn(0f, 1f)
                    lastWhistleRatio = tonalRatio
                    val ratioThresh = (0.72f - config.whistleSensitivity * 0.38f).coerceIn(0.30f, 0.70f)
                    if (tonalRatio >= ratioThresh) {
                        whistleFrames++
                        if (whistleFrames >= 6) { // ~190ms sustained whistle tone
                            whistleFrames = 0
                            fire(WakeTriggerSource.WHISTLE)
                        }
                    } else {
                        whistleFrames = (whistleFrames - 1).coerceAtLeast(0)
                    }
                } else {
                    whistleFrames = 0
                    lastWhistleRatio = 0f
                }

                // Slow adaptive noise floor tracking (ignores loud spikes)
                if (rms < ambientRms * 2.5f) {
                    ambientRms = ambientRms * 0.96f + rms * 0.04f
                }
                prevRms = rms
            }
        } catch (se: SecurityException) {
            lastAudioError = "Mic permission denied"
        } catch (_: InterruptedException) {
            // Expected on clean stop
        } catch (t: Throwable) {
            Log.w("WakeTriggerEngine", "audio wake loop stopped", t)
            lastAudioError = t.message?.take(40) ?: "Mic busy"
        } finally {
            audioListeningActive = false
            runCatching { recorder?.stop() }
            runCatching { recorder?.release() }
        }
    }

    private fun goertzelPower(samples: ShortArray, count: Int, targetFreq: Float, sampleRate: Int): Double {
        val omega = 2.0 * PI * targetFreq / sampleRate
        val coeff = 2.0 * cos(omega)
        var s0 = 0.0
        var s1 = 0.0
        var s2 = 0.0
        for (i in 0 until count) {
            s0 = samples[i].toDouble() + coeff * s1 - s2
            s2 = s1
            s1 = s0
        }
        return s1 * s1 + s2 * s2 - coeff * s1 * s2
    }

    private fun fire(source: WakeTriggerSource) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastTriggerMs < 1800L) return
        lastTriggerMs = now
        Log.i("WakeTriggerEngine", "Wake triggered by $source")
        onWake(source)
    }
}
