package com.jarvis.assistant.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Offline Sherpa-ONNX Piper VITS engine supporting downloadable Hindi (`hi_IN`) voices
 * (`pratham`, `rohan`, `priyamvada`) completely on-device with zero internet.
 *
 * Keeps RAM low by holding at most ONE active model in memory and unloading it after idle timeout.
 */
object PiperTts {
    private const val TAG = "PiperTts"
    private const val IDLE_UNLOAD_MS = 300_000L

    private val worker = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "piper-tts").apply { priority = Thread.MAX_PRIORITY }
    }
    private val main = Handler(Looper.getMainLooper())

    @Volatile private var loadedModelId: String? = null
    @Volatile private var tts: OfflineTts? = null
    @Volatile var lastError: String? = null
        private set
    private var unloadTask: java.util.concurrent.ScheduledFuture<*>? = null

    fun modelsRoot(context: Context): File = File(context.filesDir, "voice_models").apply { mkdirs() }
    fun modelDir(context: Context, modelId: String): File = File(modelsRoot(context), modelId)

    /** Returns the `.onnx` file inside [modelDir], if fully installed alongside `tokens.txt`. */
    fun findOnnx(dir: File): File? =
        dir.listFiles()?.firstOrNull { it.isFile && it.name.endsWith(".onnx") && !it.name.startsWith(".") }

    fun isInstalled(context: Context, modelId: String): Boolean {
        if (modelId == VoiceCatalog.KOKORO_EN_MODEL) return Kokoro.isInstalled(context)
        val dir = modelDir(context, modelId)
        val onnx = findOnnx(dir)
        val tokens = File(dir, "tokens.txt")
        return onnx != null && onnx.length() > 100_000L && tokens.exists()
    }

    fun storageBytes(context: Context, modelId: String): Long {
        val dir = if (modelId == VoiceCatalog.KOKORO_EN_MODEL) Kokoro.modelDir(context) else modelDir(context, modelId)
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    fun deleteModel(context: Context, modelId: String): Boolean {
        val dir = if (modelId == VoiceCatalog.KOKORO_EN_MODEL) Kokoro.modelDir(context) else modelDir(context, modelId)
        if (loadedModelId == modelId) unloadNow()
        if (modelId == VoiceCatalog.KOKORO_EN_MODEL) Kokoro.unload()
        return !dir.exists() || dir.deleteRecursively()
    }

    /**
     * Synthesizes and plays [text] offline using the downloaded Piper VITS model [modelId].
     * Applies clean linear-pitch resampling and safe volume gain without clipping.
     */
    fun speak(
        context: Context,
        modelId: String,
        text: String,
        speakerId: Int,
        speed: Float,
        pitch: Float,
        volume: Float,
        onDone: () -> Unit,
        onFailed: (() -> Unit)? = null,
    ) {
        val app = context.applicationContext
        lastError = null
        val ticket = AudioOut.interrupt()
        worker.execute {
            var playedAny = false
            var failedHere = false
            try {
                // Free Kokoro if loaded so low-RAM phones never hold two large neural TTS models at once.
                Kokoro.unload()
                val engine = ensureEngine(app, modelId) ?: throw IllegalStateException("Voice model unavailable")
                val safeSpeed = speed.coerceIn(0.65f, 1.6f)
                val audio = engine.generate(text, speakerId, safeSpeed)
                val rawRate = audio.sampleRate.coerceAtLeast(8000)
                val rawSamples = audio.samples
                if (rawSamples.isEmpty()) throw IllegalStateException("Model returned empty audio")

                // Apply subtle natural pitch scaling via sample-rate shift before AudioOut resampling.
                val shiftedRate = (rawRate * pitch.coerceIn(0.78f, 1.22f)).toInt().coerceIn(8000, 48000)
                val resampled = resampleTo24k(rawSamples, shiftedRate)
                val gain = volume.coerceIn(0.1f, 1.0f)
                if (gain < 0.99f) {
                    for (i in resampled.indices) resampled[i] = (resampled[i] * gain).coerceIn(-1f, 1f)
                }

                val out = AudioOut.Playback(ticket)
                if (out.write(resampled)) {
                    playedAny = true
                    out.finish()
                }
            } catch (e: Throwable) {
                Log.e(TAG, "Piper playback failed for $modelId", e)
                lastError = e.message ?: "Offline voice playback failed"
                failedHere = true
            } finally {
                scheduleUnload()
            }
            if (AudioOut.isCurrent(ticket)) {
                main.post(if (failedHere && !playedAny && onFailed != null) onFailed else onDone)
            }
        }
    }

    private fun ensureEngine(context: Context, modelId: String): OfflineTts? {
        if (loadedModelId == modelId && tts != null) return tts
        unloadNow()
        val dir = modelDir(context, modelId)
        val onnx = findOnnx(dir) ?: return null
        val tokens = File(dir, "tokens.txt")
        val dataDir = File(dir, "espeak-ng-data")
        val t0 = SystemClock.elapsedRealtime()
        return runCatching {
            OfflineTts(
                config = OfflineTtsConfig(
                    model = OfflineTtsModelConfig(
                        vits = OfflineTtsVitsModelConfig(
                            model = onnx.absolutePath,
                            tokens = tokens.absolutePath,
                            dataDir = if (dataDir.exists()) dataDir.absolutePath else "",
                        ),
                        numThreads = VOICE_THREADS,
                    ),
                    maxNumSentences = 1,
                )
            ).also {
                tts = it
                loadedModelId = modelId
                Log.i(TAG, "Loaded $modelId in ${SystemClock.elapsedRealtime() - t0} ms")
            }
        }.onFailure { e ->
            lastError = "Load failed: ${e.message ?: e.javaClass.simpleName}"
            Log.e(TAG, "Failed to load $modelId", e)
        }.getOrNull()
    }

    private fun resampleTo24k(input: FloatArray, fromRate: Int): FloatArray {
        if (fromRate == AudioOut.SAMPLE_RATE) return input
        val ratio = fromRate.toDouble() / AudioOut.SAMPLE_RATE
        val outLen = (input.size / ratio).toInt().coerceAtLeast(1)
        return FloatArray(outLen) { i ->
            val pos = i * ratio
            val j = pos.toInt()
            val f = (pos - j).toFloat()
            val a = input[j.coerceAtMost(input.size - 1)]
            val b = input[(j + 1).coerceAtMost(input.size - 1)]
            (a + (b - a) * f).coerceIn(-1f, 1f)
        }
    }

    private fun unloadNow() {
        unloadTask?.cancel(false)
        tts?.release()
        tts = null
        loadedModelId = null
    }

    fun unload() {
        worker.execute { unloadNow() }
    }

    private fun scheduleUnload() {
        unloadTask?.cancel(false)
        unloadTask = worker.schedule({
            unloadNow()
            Log.i(TAG, "Unloaded idle Piper voice model")
        }, IDLE_UNLOAD_MS, TimeUnit.MILLISECONDS)
    }
}
