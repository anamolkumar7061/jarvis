package com.anamol.jarvis.cursor

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.net.Uri
import android.os.SystemClock
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.sin

/**
 * Original, lightweight procedural audio synthesizer for the Cursor Sound Studio.
 * Generates clean electronic PCM tones on the fly (zero copyrighted or external audio assets),
 * with support for custom user-uploaded sound files per event via Android SAF.
 */
class CursorSoundEngine(context: Context) {
    private val app = context.applicationContext
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "jarvis-cursor-sfx").apply { isDaemon = true }
    }
    private val lastPlayedMs = mutableMapOf<CursorSoundEvent, Long>()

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

    /** Plays [event] asynchronously if enabled and not rate-limited to avoid repetitive audio. */
    fun play(event: CursorSoundEvent, config: CursorConfig, forcePreview: Boolean = false) {
        if (!forcePreview && !config.soundsEnabled) return
        val volume = if (forcePreview) config.soundMasterVolume.coerceAtLeast(0.35f) * (config.soundVolumes[event.id] ?: 0.8f).coerceAtLeast(0.5f)
        else config.volumeFor(event)
        if (volume <= 0.01f) return

        val now = SystemClock.uptimeMillis()
        val minGapMs = when (event) {
            CursorSoundEvent.MOVE, CursorSoundEvent.SCROLL -> 140L
            CursorSoundEvent.TYPING -> 65L
            else -> 40L
        }
        synchronized(lastPlayedMs) {
            val prev = lastPlayedMs[event] ?: 0L
            if (!forcePreview && now - prev < minGapMs) return
            lastPlayedMs[event] = now
        }

        executor.execute {
            val custom = File(customSoundDir, "${event.id}.sound")
            if (custom.exists() && custom.length() > 0L) {
                playCustomFile(custom, volume)
            } else {
                playSynthesized(event, volume)
            }
        }
    }

    private fun playCustomFile(file: File, volume: Float) {
        runCatching {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                setDataSource(file.absolutePath)
                setVolume(volume, volume)
                setOnCompletionListener { it.release() }
                setOnErrorListener { player, _, _ -> player.release(); true }
                prepare()
                start()
            }
            // Safety fallback guard is handled by completion listener.
            mp.isLooping = false
        }
    }

    private fun playSynthesized(event: CursorSoundEvent, volume: Float) {
        runCatching {
            val sampleRate = 22050
            val samples = synthesizePcm(event, sampleRate, volume)
            val byteSize = samples.size * 2
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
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
            track.write(samples, 0, samples.size)
            track.play()
            Thread.sleep(event.durationMs.toLong() + 40L)
            track.stop()
            track.release()
        }
    }

    fun release() {
        executor.shutdownNow()
    }

    companion object {
        /** Pure JVM PCM waveform generator (testable without Android audio hardware). */
        fun synthesizePcm(event: CursorSoundEvent, sampleRate: Int = 22050, volume: Float = 0.5f): ShortArray {
            val count = ((sampleRate * event.durationMs) / 1000).coerceAtLeast(16)
            val out = ShortArray(count)
            val amp = (volume.coerceIn(0f, 1f) * 0.35f * Short.MAX_VALUE)
            var phase = 0.0

            for (i in 0 until count) {
                val t = i.toDouble() / count
                val freq = event.freqStartHz + (event.freqEndHz - event.freqStartHz) * t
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
                        val boost = if (t > 0.45) 1.0 else 0.75
                        sin(t * PI) * boost
                    }
                    else -> {
                        // Crisp fast attack, smooth exponential-like release.
                        val attack = (t / 0.08).coerceAtMost(1.0)
                        val release = (1.0 - t) * (1.0 - t)
                        attack * release * 1.4
                    }
                }
                val raw = when (event) {
                    CursorSoundEvent.CLICK, CursorSoundEvent.TYPING -> sin(phase) + 0.25 * sin(phase * 2.0)
                    CursorSoundEvent.ERROR -> sin(phase) + 0.3 * sin(phase * 1.5)
                    else -> sin(phase)
                }
                out[i] = (raw * amp * envelope).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
            return out
        }
    }
}
