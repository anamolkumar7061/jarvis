package com.anamol.jarvis.cursor

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.sin

/**
 * Component #7 — Cursor Sound Engine.
 * Supports all 20 cursor sound events across 3 distinct synthesized palettes (Minimal, Digital,
 * Mechanical), separate mute toggle, AudioFocusRequest (API 26+), single-active-track `stopAll()`
 * cancellation, per-event rate limiting, and custom SAF audio files.
 */
class CursorSoundEngine(context: Context) {
    private val app = context.applicationContext
    private val audioManager = app.getSystemService(AudioManager::class.java)
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "jarvis-cursor-sfx").apply { isDaemon = true }
    }
    private val lastPlayedMs = mutableMapOf<CursorSoundEvent, Long>()
    private val activeTrack = AtomicReference<AudioTrack?>(null)
    private val activePlayer = AtomicReference<MediaPlayer?>(null)

    @Volatile
    var lastError: String = ""
        private set

    private val audioAttrs: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    private val focusRequest: AudioFocusRequest? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(audioAttrs)
            .setWillPauseWhenDucked(false)
            .build()
    } else null

    val customSoundDir: File
        get() = File(app.filesDir, "cursor_sounds").apply { mkdirs() }

    /** Saves a user-selected sound file into private app storage for [event]. */
    fun importCustomSound(event: CursorSoundEvent, uri: Uri): Boolean = runCatching {
        val dest = File(customSoundDir, "${event.id}.sound")
        app.contentResolver.openInputStream(uri)?.use { input ->
            dest.outputStream().use { out -> input.copyTo(out) }
        } ?: return false
        if (dest.length() == 0L) {
            dest.delete()
            return false
        }
        true
    }.getOrDefault(false)

    fun hasCustomSound(event: CursorSoundEvent): Boolean =
        File(customSoundDir, "${event.id}.sound").let { it.exists() && it.length() > 0L }

    fun clearCustomSound(event: CursorSoundEvent) {
        File(customSoundDir, "${event.id}.sound").delete()
    }

    /** Plays [event] asynchronously if enabled, unmuted, and not rate-limited. */
    fun play(
        event: CursorSoundEvent,
        config: CursorConfig,
        forcePreview: Boolean = false,
        styleOverride: CursorSoundStyle? = null,
    ) {
        if (!forcePreview && (!config.soundsEnabled || config.soundMuted)) return
        val volume = if (forcePreview) {
            config.soundMasterVolume.coerceAtLeast(0.35f) *
                (config.soundVolumes[event.id] ?: 0.8f).coerceAtLeast(0.5f)
        } else {
            config.volumeFor(event)
        }
        if (volume <= 0.01f) return

        val now = SystemClock.uptimeMillis()
        val minGapMs = when (event) {
            CursorSoundEvent.MOVE, CursorSoundEvent.SCROLL, CursorSoundEvent.DRAG_MOVE -> 140L
            CursorSoundEvent.TYPING, CursorSoundEvent.WORD_NAV -> 65L
            else -> 40L
        }
        synchronized(lastPlayedMs) {
            val prev = lastPlayedMs[event] ?: 0L
            if (!forcePreview && now - prev < minGapMs) return
            lastPlayedMs[event] = now
        }

        val style = styleOverride ?: config.soundStyle
        runCatching {
            executor.execute {
                val custom = File(customSoundDir, "${event.id}.sound")
                if (custom.exists() && custom.length() > 0L) {
                    playCustomFile(custom, volume)
                } else {
                    playSynthesized(event, style, volume)
                }
            }
        }.onFailure { lastError = it.message.orEmpty() }
    }

    /** Immediately stops any ongoing sound playback (called on Stop/Cancel/Destroy). */
    fun stopAll() {
        activeTrack.getAndSet(null)?.let { track ->
            runCatching {
                track.pause()
                track.flush()
                track.stop()
                track.release()
            }
        }
        activePlayer.getAndSet(null)?.let { mp ->
            runCatching {
                if (mp.isPlaying) mp.stop()
                mp.release()
            }
        }
        abandonFocus()
    }

    private fun requestFocus() {
        val req = focusRequest ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { audioManager?.requestAudioFocus(req) }
        }
    }

    private fun abandonFocus() {
        val req = focusRequest ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { audioManager?.abandonAudioFocusRequest(req) }
        }
    }

    private fun playCustomFile(file: File, volume: Float) {
        stopAll()
        requestFocus()
        runCatching {
            val mp = MediaPlayer().apply {
                setAudioAttributes(audioAttrs)
                setDataSource(file.absolutePath)
                setVolume(volume, volume)
                isLooping = false
                setOnCompletionListener { player ->
                    if (activePlayer.compareAndSet(player, null)) abandonFocus()
                    runCatching { player.release() }
                }
                setOnErrorListener { player, _, _ ->
                    if (activePlayer.compareAndSet(player, null)) abandonFocus()
                    runCatching { player.release() }
                    true
                }
                prepare()
                start()
            }
            activePlayer.set(mp)
        }.onFailure {
            lastError = it.message.orEmpty()
            abandonFocus()
        }
    }

    private fun playSynthesized(event: CursorSoundEvent, style: CursorSoundStyle, volume: Float) {
        stopAll()
        requestFocus()
        var track: AudioTrack? = null
        try {
            val sampleRate = 22050
            val samples = synthesizePcm(event, sampleRate, volume, style)
            val byteSize = samples.size * 2
            track = AudioTrack.Builder()
                .setAudioAttributes(audioAttrs)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(byteSize.coerceAtLeast(2048))
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            activeTrack.set(track)
            track.write(samples, 0, samples.size)
            track.play()
            Thread.sleep(event.durationMs.toLong() + 30L)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        } catch (t: Throwable) {
            lastError = t.message.orEmpty()
        } finally {
            if (track != null && activeTrack.compareAndSet(track, null)) {
                runCatching { track.stop() }
                runCatching { track.release() }
                abandonFocus()
            }
        }
    }

    fun release() {
        stopAll()
        executor.shutdownNow()
    }

    companion object {
        /**
         * Pure JVM PCM waveform generator (testable without Android audio hardware).
         * Supports all 20 events × 3 sound styles ([CursorSoundStyle]).
         */
        fun synthesizePcm(
            event: CursorSoundEvent,
            sampleRate: Int = 22050,
            volume: Float = 0.5f,
            style: CursorSoundStyle = CursorSoundStyle.MINIMAL,
        ): ShortArray {
            val count = ((sampleRate * event.durationMs) / 1000).coerceAtLeast(16)
            val out = ShortArray(count)
            val amp = volume.coerceIn(0f, 1f) * 0.35f * Short.MAX_VALUE
            var phase = 0.0

            val pitchMul = style.pitchMul
            val harmonic = style.harmonicGain

            for (i in 0 until count) {
                val t = i.toDouble() / count
                val freq = (event.freqStartHz + (event.freqEndHz - event.freqStartHz) * t) * pitchMul
                phase += (2.0 * PI * freq) / sampleRate

                val envelope = when (event) {
                    CursorSoundEvent.DOUBLE_CLICK -> {
                        if (t in 0.38..0.55) 0.0
                        else {
                            val local = if (t < 0.38) t / 0.38 else (t - 0.55) / 0.45
                            sin(local.coerceIn(0.0, 1.0) * PI)
                        }
                    }
                    CursorSoundEvent.TASK_COMPLETE -> {
                        val boost = if (t > 0.45) 1.0 else 0.72
                        sin(t * PI) * boost
                    }
                    CursorSoundEvent.PERMISSION_REQUIRED -> {
                        // Two subtle reminder pulses
                        if (t in 0.42..0.58) 0.0 else sin(((if (t < 0.42) t / 0.42 else (t - 0.58) / 0.42).coerceIn(0.0, 1.0)) * PI)
                    }
                    CursorSoundEvent.LONG_PRESS -> {
                        val attack = (t / 0.12).coerceAtMost(1.0)
                        val release = (1.0 - t)
                        attack * release
                    }
                    else -> {
                        val attack = (t / 0.08).coerceAtMost(1.0)
                        val release = (1.0 - t) * (1.0 - t)
                        attack * release * 1.4
                    }
                }

                val baseWave = when (event) {
                    CursorSoundEvent.CLICK, CursorSoundEvent.TYPING, CursorSoundEvent.WORD_NAV ->
                        sin(phase) + (0.25 + harmonic) * sin(phase * 2.0)
                    CursorSoundEvent.ERROR, CursorSoundEvent.CANCELLED ->
                        sin(phase) + (0.30 + harmonic * 0.5) * sin(phase * 1.5)
                    CursorSoundEvent.DRAG_START, CursorSoundEvent.DRAG_RELEASE ->
                        sin(phase) + harmonic * sin(phase * 3.0)
                    else ->
                        sin(phase) + harmonic * sin(phase * 2.0)
                }

                // Mechanical style adds a subtle tactile click transient in the first 12% of samples.
                val transient = if (style == CursorSoundStyle.MECHANICAL && t < 0.12) {
                    (1.0 - t / 0.12) * 0.25 * sin(phase * 4.0)
                } else 0.0

                val sample = (baseWave + transient) * amp * envelope
                out[i] = sample.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
            return out
        }
    }
}
