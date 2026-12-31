package com.jarvis.assistant.cursor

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
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.sin

/**
 * Component #7 — Cursor Sound Engine (PART B upgraded).
 * Supports all 20 cursor sound events × 3 acoustic palettes + Custom SAF imports, per-action
 * sound slot assignments (`01 (Default)`, `02 (Crisp)`, `03 (Warm)`), event priority gating,
 * epoch-based stale-cue rejection (no delayed cues after cancel/completion), per-event throttling,
 * single-track overlap prevention, and Android AudioFocusRequest management.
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
    private val activeEpoch = AtomicLong(1L)
    private val activeEventPriority = AtomicInteger(-1)
    private val lastHighPriorityAtMs = AtomicLong(0L)

    @Volatile
    var lastError: String = ""
        private set

    private val audioAttrs: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    private val focusRequest: AudioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(audioAttrs)
        .setWillPauseWhenDucked(false)
        .build()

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

    /** Advances audio epoch so any queued low-priority playback from a finished/cancelled task is dropped. */
    fun cancelTransientSounds() {
        activeEpoch.incrementAndGet()
        if (activeEventPriority.get() < 4) {
            stopActivePlaybackOnly()
        }
    }

    /** Plays [event] asynchronously if enabled, unmuted, prioritized, and not rate-limited. */
    fun play(
        event: CursorSoundEvent,
        config: CursorConfig,
        forcePreview: Boolean = false,
        styleOverride: CursorSoundStyle? = null,
        profileOverride: CursorSoundProfile? = null,
    ) {
        val muted = config.soundMuted || (!config.soundsEnabled && !forcePreview)
        if (!forcePreview && muted) return

        val effectiveVolume = when {
            forcePreview -> {
                val base = profileOverride?.volumes?.get(event.id) ?: config.soundVolumes[event.id] ?: 0.8f
                (profileOverride?.masterVolume ?: config.soundMasterVolume).coerceAtLeast(0.35f) *
                    base.coerceAtLeast(0.5f)
            }
            profileOverride != null -> {
                (profileOverride.volumes[event.id] ?: 0.75f).coerceIn(0f, 1f) *
                    profileOverride.masterVolume.coerceIn(0f, 1f)
            }
            else -> config.volumeFor(event)
        }
        if (effectiveVolume <= 0.01f) return

        val now = SystemClock.uptimeMillis()

        // Priority guard: never let rapid low-priority move/scroll sounds interrupt click/complete/error sounds.
        if (!forcePreview && event.priority <= 1) {
            val highElapsed = now - lastHighPriorityAtMs.get()
            if (highElapsed in 0..140L || activeEventPriority.get() >= 3) {
                return
            }
        }
        if (event.priority >= 3) {
            lastHighPriorityAtMs.set(now)
        }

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

        val style = styleOverride ?: profileOverride?.style ?: config.soundStyle
        val variantIdx = when {
            profileOverride != null -> variantFromString(profileOverride.assignments[event.id])
            else -> config.assignmentVariantIndex(event)
        }
        val queuedEpoch = activeEpoch.get()

        runCatching {
            executor.execute {
                // Drop stale non-terminal sounds queued before task cancellation/completion.
                if (!forcePreview && queuedEpoch != activeEpoch.get() && event.priority < 4) {
                    return@execute
                }
                val custom = File(customSoundDir, "${event.id}.sound")
                if (custom.exists() && custom.length() > 0L) {
                    playCustomFile(custom, effectiveVolume, event.priority)
                } else {
                    playSynthesized(event, style, effectiveVolume, variantIdx)
                }
            }
        }.onFailure { lastError = it.message.orEmpty() }
    }

    /** Immediately stops any ongoing sound playback and drops queued stale sounds. */
    fun stopAll() {
        activeEpoch.incrementAndGet()
        stopActivePlaybackOnly()
    }

    private fun stopActivePlaybackOnly() {
        activeEventPriority.set(-1)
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
        runCatching { audioManager?.requestAudioFocus(focusRequest) }
    }

    private fun abandonFocus() {
        runCatching { audioManager?.abandonAudioFocusRequest(focusRequest) }
    }

    private fun playCustomFile(file: File, volume: Float, priority: Int) {
        stopActivePlaybackOnly()
        activeEventPriority.set(priority)
        requestFocus()
        runCatching {
            val mp = MediaPlayer().apply {
                setAudioAttributes(audioAttrs)
                setDataSource(file.absolutePath)
                setVolume(volume, volume)
                isLooping = false
                setOnCompletionListener { player ->
                    if (activePlayer.compareAndSet(player, null)) {
                        activeEventPriority.set(-1)
                        abandonFocus()
                    }
                    runCatching { player.release() }
                }
                setOnErrorListener { player, _, _ ->
                    if (activePlayer.compareAndSet(player, null)) {
                        activeEventPriority.set(-1)
                        abandonFocus()
                    }
                    runCatching { player.release() }
                    true
                }
                prepare()
                start()
            }
            activePlayer.set(mp)
        }.onFailure {
            lastError = it.message.orEmpty()
            activeEventPriority.set(-1)
            abandonFocus()
        }
    }

    private fun playSynthesized(
        event: CursorSoundEvent,
        style: CursorSoundStyle,
        volume: Float,
        variantIndex: Int,
    ) {
        stopActivePlaybackOnly()
        activeEventPriority.set(event.priority)
        requestFocus()
        var track: AudioTrack? = null
        try {
            val sampleRate = 22050
            val samples = synthesizePcm(event, sampleRate, volume, style, variantIndex)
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
                activeEventPriority.set(-1)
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
        private fun variantFromString(raw: String?): Int = when {
            raw == null -> 0
            raw.startsWith("02") -> 1
            raw.startsWith("03") -> 2
            else -> 0
        }

        /**
         * Pure JVM PCM waveform generator (testable without Android audio hardware).
         * Supports all 20 events × 3 sound styles × 3 assignment variants (0, 1, 2).
         */
        fun synthesizePcm(
            event: CursorSoundEvent,
            sampleRate: Int = 22050,
            volume: Float = 0.5f,
            style: CursorSoundStyle = CursorSoundStyle.MINIMAL,
            variantIndex: Int = 0,
        ): ShortArray {
            val count = ((sampleRate * event.durationMs) / 1000).coerceAtLeast(16)
            val out = ShortArray(count)
            val amp = volume.coerceIn(0f, 1f) * 0.35f * Short.MAX_VALUE
            var phase = 0.0

            val variantPitch = when (variantIndex) {
                1 -> 1.18
                2 -> 0.84
                else -> 1.0
            }
            val pitchMul = style.pitchMul * variantPitch
            val harmonic = (style.harmonicGain + variantIndex * 0.06).coerceAtMost(0.65)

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
