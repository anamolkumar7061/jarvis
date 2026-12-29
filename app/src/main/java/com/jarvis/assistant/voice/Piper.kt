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
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * A Hindi voice for Piper (rhasspy/piper-voices, MIT), converted to sherpa-onnx VITS bundles. The three voices are
 * medium quality, quantized to int8 (~21 MB each); the model files live outside the APK and are downloaded on demand.
 */
data class PiperVoice(
    val id: String,
    val name: String,
    val description: String,
    /** File name of the ONNX model inside the voice folder. */
    val fileName: String,
    val url: String,
    val sizeBytes: Long,
) {
    val sizeLabel: String get() = com.jarvis.assistant.runtime.OfflineModels.formatSize(sizeBytes)
}

val PIPER_HINDI_VOICES = listOf(
    PiperVoice(
        id = "priyamvada", name = "Priyamvada", description = "Hindi female",
        fileName = "hi_IN-priyamvada-medium.onnx",
        url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-hi_IN-priyamvada-medium-int8.tar.bz2",
        sizeBytes = 21_097_319L,
    ),
    PiperVoice(
        id = "pratham", name = "Pratham", description = "Hindi male",
        fileName = "hi_IN-pratham-medium.onnx",
        url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-hi_IN-pratham-medium-int8.tar.bz2",
        sizeBytes = 20_987_965L,
    ),
    PiperVoice(
        id = "rohan", name = "Rohan", description = "Hindi male",
        fileName = "hi_IN-rohan-medium.onnx",
        url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-hi_IN-rohan-medium-int8.tar.bz2",
        sizeBytes = 21_064_499L,
    ),
)

/** Looks up a voice by id; unknown or missing ids fall back to the first voice. Pure, so unit-testable. */
fun piperVoice(id: String?): PiperVoice = PIPER_HINDI_VOICES.firstOrNull { it.id == id } ?: PIPER_HINDI_VOICES.first()

/**
 * Linear resampling to the shared 24 kHz output. Piper Hindi models produce 22.05 kHz, which would otherwise play
 * about 9% too fast. Pure, so unit-testable.
 */
internal fun resampleTo24k(samples: FloatArray, from: Int, to: Int = AudioOut.SAMPLE_RATE): FloatArray {
    if (samples.isEmpty() || from <= 0 || from == to) return samples
    val outSize = (samples.size.toLong() * to / from).toInt().coerceAtLeast(1)
    val ratio = from.toDouble() / to
    return FloatArray(outSize) { i ->
        val pos = i * ratio
        val j = pos.toInt()
        val a = samples[j.coerceAtMost(samples.lastIndex)]
        val b = samples[(j + 1).coerceAtMost(samples.lastIndex)]
        a + (b - a) * (pos - j).toFloat()
    }
}

/**
 * On-device Hindi speech with Piper voices (via sherpa-onnx VITS). Kept light like [Kokoro]:
 * - one engine at a time, loaded when first needed and unloaded after 10 minutes idle or on memory pressure;
 * - prepared sentences for streamed replies;
 * - generated audio is resampled to the shared 24 kHz [AudioOut] stream;
 * - failures never crash: the caller falls back to another voice.
 */
object PiperTts {
    private const val TAG = "PiperTts"
    const val ENGINE = "piper"
    private const val IDLE_UNLOAD_MS = 600_000L
    private const val RETRY_LOAD_MS = 60_000L

    private val worker = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "piper-tts").apply { priority = Thread.MAX_PRIORITY }
    }
    private val player = Executors.newSingleThreadExecutor { r ->
        Thread(r, "piper-player").apply { priority = Thread.MAX_PRIORITY }
    }
    private val speed = VoiceSpeed()
    private val main = Handler(Looper.getMainLooper())
    private val ticketSeq = AtomicInteger()

    @Volatile private var tts: OfflineTts? = null
    @Volatile private var loadedVoiceId: String? = null
    private var unloadTask: java.util.concurrent.ScheduledFuture<*>? = null

    @Volatile var lastError: String? = null
        private set
    @Volatile private var failedAt = 0L
    @Volatile private var failedVoice: String? = null

    /** True when the last load attempt failed recently, so callers should use another voice instead. */
    val failed: Boolean get() = failedAt != 0L && SystemClock.elapsedRealtime() - failedAt < RETRY_LOAD_MS
    val lastSamplesPlayed get() = AudioOut.lastSamplesPlayed

    fun voices(): List<PiperVoice> = PIPER_HINDI_VOICES
    fun voice(id: String?): PiperVoice = piperVoice(id)
    fun dir(context: Context, voiceId: String = voice(null).id): File =
        File(File(context.filesDir, "piper"), voice(voiceId).id)
    fun modelFile(context: Context, voice: PiperVoice = voice(null)): File = File(dir(context, voice.id), voice.fileName)

    fun isInstalled(context: Context, voiceId: String = voice(null).id): Boolean {
        val voice = voice(voiceId)
        val dir = dir(context, voice.id)
        val model = File(dir, voice.fileName)
        return model.isFile && model.length() > 1_000_000L &&
            File(dir, "tokens.txt").isFile && File(dir, "espeak-ng-data").isDirectory
    }

    fun installedVoices(context: Context): List<PiperVoice> = PIPER_HINDI_VOICES.filter { isInstalled(context, it.id) }

    /** A voice can speak now if it is downloaded and did not just fail to load. */
    fun isReady(context: Context, voiceId: String): Boolean =
        isInstalled(context, voiceId) && !(failed && failedVoice == voice(voiceId).id)

    fun delete(context: Context, voiceId: String) {
        val voice = voice(voiceId)
        worker.execute {
            if (loadedVoiceId == voice.id) releaseEngine()
            dir(context, voice.id).deleteRecursively()
        }
    }

    /** Loads the voice in the background so the next reply has no delay. */
    fun warmUp(context: Context, voiceId: String) {
        val app = context.applicationContext
        if (!isReady(app, voiceId)) return
        worker.execute { engine(app, voice(voiceId)); scheduleUnload() }
    }

    /**
     * Speaks [text] with [voiceId]. Anything already being said is cut off. [onDone] runs on the main thread when
     * playback finishes (not when replaced); [onFailed] runs instead when nothing could be heard.
     */
    fun speak(
        context: Context, text: String, voiceId: String, speed: Float,
        onDone: () -> Unit, onFailed: (() -> Unit)? = null,
    ) {
        val app = context.applicationContext
        lastError = null
        val queuedAt = SystemClock.elapsedRealtime()
        val ticket = AudioOut.interrupt()
        val voice = voice(voiceId)
        val key = key(text, voice.id, speed)
        var wasPrepared = true
        val speech = synchronized(prepared) {
            val ready = prepared.remove(key)?.takeIf { !it.cancelled }
            prepared.values.forEach { it.cancelled = true }
            prepared.clear()
            ready
        } ?: start(app, voice, text, speed, playing = true).also { wasPrepared = false }
        player.execute {
            var firstAudioAt = 0L
            var failedHere = false
            try {
                val out = AudioOut.Playback(ticket)
                while (true) {
                    val chunk = speech.audio.poll(50, TimeUnit.MILLISECONDS)
                    if (chunk == null) {
                        if (!AudioOut.isCurrent(ticket)) break
                        continue
                    }
                    if (chunk === END) { out.finish(); break }
                    if (firstAudioAt == 0L) firstAudioAt = SystemClock.elapsedRealtime()
                    if (!out.write(chunk)) break
                }
            } catch (e: Throwable) {
                Log.e(TAG, "playback failed", e)
                lastError = "Speaking failed: $e"
                failedHere = true
            }
            if (!AudioOut.isCurrent(ticket)) speech.cancelled = true
            Log.i(TAG, "timing firstAudio=${if (firstAudioAt == 0L) -1 else firstAudioAt - queuedAt}ms " +
                "total=${SystemClock.elapsedRealtime() - queuedAt}ms prepared=$wasPrepared chars=${text.length}")
            val silent = firstAudioAt == 0L && (failedHere || speech.failed)
            if (AudioOut.isCurrent(ticket)) main.post(if (silent && onFailed != null) onFailed else onDone)
        }
    }

    /** Starts making the next sentence while the current one plays. Only one prepared utterance is kept. */
    fun prepare(context: Context, text: String, voiceId: String, speed: Float) {
        val app = context.applicationContext
        val voice = voice(voiceId)
        if (!isReady(app, voice.id)) return
        val key = key(text, voice.id, speed)
        synchronized(prepared) {
            if (key in prepared) return
            prepared.values.forEach { it.cancelled = true }
            prepared.clear()
            prepared[key] = start(app, voice, text, speed, playing = false)
        }
    }

    fun stop() {
        synchronized(prepared) {
            prepared.values.forEach { it.cancelled = true }
            prepared.clear()
        }
        AudioOut.stop()
    }

    fun unload() {
        worker.execute {
            unloadTask?.cancel(false)
            releaseEngine()
            Log.i(TAG, "unloaded: low memory")
        }
    }

    private class Speech(val pacer: SpeechPacer) {
        val audio = LinkedBlockingQueue<FloatArray>()
        @Volatile var cancelled = false
        @Volatile var failed = false
    }

    private val END = FloatArray(0)
    private val prepared = HashMap<String, Speech>()

    private fun key(text: String, voiceId: String, speed: Float) = "$voiceId|${(speed * 100).toInt()}|$text"

    private fun start(app: Context, voice: PiperVoice, text: String, speed: Float, playing: Boolean): Speech {
        val pacer = SpeechPacer(this.speed, 48, 140)
        if (playing) pacer.startPlaying()
        val speech = Speech(pacer)
        worker.execute {
            try {
                if (speech.cancelled) return@execute
                val engine = engine(app, voice) ?: throw IllegalStateException("Piper voice unavailable")
                val rate = engine.sampleRate().let { if (it > 0) it else 22050 }
                val t0 = SystemClock.elapsedRealtime()
                makePaced(text, pacer, rate, out = { chunk ->
                    speech.audio += resampleTo24k(chunk, rate)
                    !speech.cancelled
                }) { piece, emit ->
                    val audio = engine.generate(piece, 0, speed)
                    if (audio.samples.isNotEmpty()) emit(audio.samples)
                }
                Log.i(TAG, "made ${text.length} chars in ${SystemClock.elapsedRealtime() - t0}ms with ${voice.name} (${rate} Hz)")
            } catch (e: Throwable) {
                Log.e(TAG, "speak failed", e)
                lastError = "Speaking failed: $e"
                speech.failed = true
            } finally {
                speech.audio += END
                scheduleUnload()
            }
        }
        return speech
    }

    private fun engine(context: Context, voice: PiperVoice): OfflineTts? {
        tts?.let { if (loadedVoiceId == voice.id) return it else releaseEngine() }
        if (failed && failedVoice == voice.id) return null
        return try {
            val dir = dir(context, voice.id)
            val t0 = SystemClock.elapsedRealtime()
            OfflineTts(
                config = OfflineTtsConfig(
                    model = OfflineTtsModelConfig(
                        vits = OfflineTtsVitsModelConfig(
                            model = File(dir, voice.fileName).absolutePath,
                            lexicon = "",
                            tokens = File(dir, "tokens.txt").absolutePath,
                            dataDir = File(dir, "espeak-ng-data").absolutePath,
                        ),
                        numThreads = 2,
                        provider = "cpu",
                        debug = false,
                    ),
                    maxNumSentences = 1,
                ),
            ).also {
                tts = it
                loadedVoiceId = voice.id
                failedAt = 0L
                failedVoice = null
                Log.i(TAG, "loaded ${voice.name} in ${SystemClock.elapsedRealtime() - t0} ms at ${it.sampleRate()} Hz")
            }
        } catch (e: Throwable) { // native errors included: fall back, never crash
            Log.e(TAG, "load failed", e)
            lastError = "Loading failed: $e"
            failedAt = SystemClock.elapsedRealtime().coerceAtLeast(1L)
            failedVoice = voice.id
            null
        }
    }

    private fun releaseEngine() {
        runCatching { tts?.release() }
        tts = null
        loadedVoiceId = null
    }

    private fun scheduleUnload() {
        unloadTask?.cancel(false)
        unloadTask = worker.schedule({ releaseEngine(); Log.i(TAG, "unloaded after idle") }, IDLE_UNLOAD_MS, TimeUnit.MILLISECONDS)
    }
}
