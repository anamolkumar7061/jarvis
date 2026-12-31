package com.jarvis.assistant.voice

import android.content.Context
import com.jarvis.assistant.CLOUD_VOICES
import com.jarvis.assistant.Settings
import com.jarvis.assistant.ai.AiMode
import com.jarvis.assistant.ai.Endpoints
import java.util.Locale

interface VoiceEngine {
    /** Speak [text], replacing anything currently being said. [onDone] runs on the main thread. */
    fun speak(text: String, onDone: () -> Unit)
    fun shutdown()
}

/**
 * The voice Jarvis talks with: integrates Voice Studio profiles (offline Hindi/English Piper VITS,
 * Kokoro Neural, Cloud providers, and Android Device TTS) with automatic, visible backup fallback,
 * pitch/speed/volume controls, and pronunciation preferences.
 */
class Speaker(context: Context, private val offlineOnly: Boolean = false) {
    private val app = context.applicationContext
    private val settings = Settings(app)
    private val studio = VoiceStudioPrefs(app)
    private val system by lazy { SystemVoice(app) }
    private val cloud by lazy { CloudVoice() }

    private var usedSystem = false
    private var usedCloud = false
    private var speakingWithSystem = false
    private var speakingWithKokoro = false
    private var speakingWithPiper = false
    private var configurationError: String? = null

    /** Name of the voice actually playing the most recent utterance (never silently hidden). */
    @Volatile var activeVoiceLabel: String = ""
        private set
    @Volatile var usedFallback: Boolean = false
        private set

    val playbackFailed
        get() = (speakingWithSystem && system.playbackFailed) ||
            (speakingWithKokoro && Kokoro.lastError != null) ||
            (speakingWithPiper && PiperTts.lastError != null)

    val canSpeakOffline
        get() = kokoroReady || PiperTts.isInstalled(app, studio.defaultVoiceId.let { VoiceCatalog.findById(it)?.modelId ?: "" })

    /** Whether the current speech can report its loudness (everything except Android's voice). */
    @Volatile private var measurable = false

    val usingKokoro get() = settings.voiceEngine == "kokoro" && kokoroReady
    private val kokoroReady get() = Kokoro.isInstalled(app) && !Kokoro.failed

    /** The cloud voice's settings for [cloudId], or null if not configured with a required key. */
    private fun cloudConfigFor(cloudId: String, overrideVoice: String? = null) =
        CLOUD_VOICES.firstOrNull { it.id == cloudId }?.let { preset ->
            settings.cloudVoice(preset.id).let { base ->
                if (!overrideVoice.isNullOrBlank()) base.copy(voice = overrideVoice) else base
            }.takeIf { !preset.needsKey || it.apiKey.isNotBlank() }
        }

    private fun cloudConfig() = CLOUD_VOICES.firstOrNull { it.id == settings.voiceEngine }?.let { preset ->
        cloudConfigFor(preset.id)
    }

    /** The last problem with the chosen voice, for Settings / Voice Studio. */
    val lastError: String?
        get() = configurationError
            ?: when (settings.voiceEngine) {
                "piper" -> PiperTts.lastError
                in CLOUD_VOICES.map { it.id } -> cloud.lastError
                else -> Kokoro.lastError
            }

    fun speak(text: String, onDone: () -> Unit = {}) {
        val speakStartMs = android.os.SystemClock.elapsedRealtime()
        val trackedDone: () -> Unit = {
            com.jarvis.assistant.perf.PerformanceEngine.voiceLatency.record(
                (android.os.SystemClock.elapsedRealtime() - speakStartMs).coerceAtLeast(1L),
            )
            onDone()
        }
        configurationError = null
        speakingWithSystem = false
        speakingWithKokoro = false
        speakingWithPiper = false
        usedFallback = false

        val primaryEntry = VoiceCatalog.findById(studio.defaultVoiceId)
        val langCode = resolveLanguage(text, primaryEntry)
        val preparedText = studio.formatTextForSpeech(text, langCode)
        val effSpeed = studio.effectiveSpeed()
        val effPitch = studio.effectivePitch()
        val effVol = studio.volume

        if (offlineOnly) {
            if (primaryEntry?.engine == VoiceEngineType.PIPER_SHERPA && PiperTts.isInstalled(app, primaryEntry.modelId)) {
                speakingWithPiper = true
                measurable = true
                activeVoiceLabel = primaryEntry.displayName
                PiperTts.speak(app, primaryEntry.modelId, preparedText, primaryEntry.speakerId, effSpeed, effPitch, effVol, trackedDone)
            } else if (kokoroReady) {
                speakingWithKokoro = true
                measurable = true
                activeVoiceLabel = "Kokoro"
                Kokoro.speak(app, preparedText, settings.kokoroSpeaker, effSpeed, trackedDone)
            } else {
                android.os.Handler(android.os.Looper.getMainLooper()).post(trackedDone)
            }
            return
        }

        // Handle explicit Voice Studio Sherpa-ONNX Piper Hindi model when selected and installed
        if (settings.voiceEngine == "piper" && primaryEntry?.engine == VoiceEngineType.PIPER_SHERPA) {
            if (PiperTts.isInstalled(app, primaryEntry.modelId)) {
                speakingWithPiper = true
                measurable = true
                activeVoiceLabel = studio.customNameFor(primaryEntry.id) ?: primaryEntry.displayName
                PiperTts.speak(app, primaryEntry.modelId, preparedText, primaryEntry.speakerId, effSpeed, effPitch, effVol, trackedDone) {
                    usedFallback = true
                    speakBackup(preparedText, langCode, effSpeed, effPitch, effVol, trackedDone)
                }
                return
            } else {
                usedFallback = true
                speakBackup(preparedText, langCode, effSpeed, effPitch, effVol, trackedDone)
                return
            }
        }

        // Handle custom multi-profile Voice API if active
        val customProfile = if (settings.voiceEngine == "custom_profile") VoiceProviderManager.get(app).defaultProfile() else null
        val config = customProfile?.toCloudConfig() ?: cloudConfig()
        if (settings.aiMode == AiMode.OFFLINE) {
            speakLocally(preparedText, langCode, effSpeed, effPitch, effVol, trackedDone)
        } else if (config != null && Endpoints.secure(config.baseUrl)) {
            usedCloud = true
            measurable = true
            activeVoiceLabel = customProfile?.name ?: primaryEntry?.displayName ?: config.id
            cloud.speak(config, preparedText, effSpeed, trackedDone) {
                usedFallback = true
                speakLocally(preparedText, langCode, effSpeed, effPitch, effVol, trackedDone)
            }
        } else {
            if (config != null) configurationError = "Update the voice server address to use HTTPS."
            speakLocally(preparedText, langCode, effSpeed, effPitch, effVol, trackedDone)
        }
    }

    /**
     * Test-before-download preview player:
     * Uses downloaded offline model if installed, live Cloud API if configured with key,
     * otherwise plays an honest Device TTS sample in the matching language/accent and pitch.
     */
    fun previewVoice(
        entry: VoiceEntry,
        rawText: String,
        onStatus: (String) -> Unit,
        onDone: () -> Unit,
    ) {
        val text = studio.formatTextForSpeech(rawText.ifBlank {
            if (entry.languageCode.startsWith("hi")) VoiceCatalog.SAMPLE_HINDI else VoiceCatalog.SAMPLE_ENGLISH
        }, entry.languageCode)
        val effSpeed = studio.effectiveSpeed()
        val effPitch = studio.effectivePitch()
        val effVol = studio.volume
        usedFallback = false
        activeVoiceLabel = studio.customNameFor(entry.id) ?: entry.displayName

        when (entry.engine) {
            VoiceEngineType.PIPER_SHERPA -> {
                if (PiperTts.isInstalled(app, entry.modelId)) {
                    speakingWithPiper = true
                    measurable = true
                    onStatus("Playing offline model · ${entry.engine.label}")
                    PiperTts.speak(app, entry.modelId, text, entry.speakerId, effSpeed, effPitch, effVol, onDone) {
                        usedFallback = true
                        onStatus("Offline model failed — playing device sample fallback")
                        speakWithSystem(text, entry.languageCode, effSpeed, effPitch, effVol, onDone)
                    }
                } else {
                    usedFallback = true
                    onStatus("Device preview (${entry.languageLabel}) — download model for full offline voice")
                    speakWithSystem(text, entry.languageCode, effSpeed, effPitch, effVol, onDone)
                }
            }
            VoiceEngineType.KOKORO -> {
                if (kokoroReady) {
                    speakingWithKokoro = true
                    measurable = true
                    onStatus("Playing offline model · Kokoro Neural")
                    Kokoro.speak(app, text, entry.speakerId, effSpeed, onDone) {
                        usedFallback = true
                        onStatus("Kokoro unavailable — playing device sample fallback")
                        speakWithSystem(text, entry.languageCode, effSpeed, effPitch, effVol, onDone)
                    }
                } else {
                    usedFallback = true
                    onStatus("Device preview (${entry.languageLabel}) — download Kokoro for neural voice")
                    speakWithSystem(text, entry.languageCode, effSpeed, effPitch, effVol, onDone)
                }
            }
            VoiceEngineType.SYSTEM -> {
                onStatus("Playing built-in device voice · ${entry.languageLabel}")
                speakWithSystem(text, entry.languageCode, effSpeed, effPitch, effVol, onDone)
            }
            VoiceEngineType.CLOUD_GEMINI,
            VoiceEngineType.CLOUD_OPENAI,
            VoiceEngineType.CLOUD_ELEVENLABS,
            VoiceEngineType.CLOUD_FISH,
            VoiceEngineType.CLOUD_CUSTOM -> {
                val cloudId = when (entry.engine) {
                    VoiceEngineType.CLOUD_GEMINI -> "gemini"
                    VoiceEngineType.CLOUD_OPENAI -> "openai"
                    VoiceEngineType.CLOUD_ELEVENLABS -> "elevenlabs"
                    VoiceEngineType.CLOUD_FISH -> "fish"
                    else -> "custom"
                }
                val cfg = cloudConfigFor(cloudId, entry.cloudVoiceName)
                if (cfg != null && Endpoints.secure(cfg.baseUrl)) {
                    usedCloud = true
                    measurable = true
                    onStatus("Generating live cloud preview · ${entry.engine.label}")
                    cloud.speak(cfg, text, effSpeed, onDone) { err ->
                        usedFallback = true
                        onStatus("Cloud preview unavailable ($err) — playing device sample")
                        speakWithSystem(text, entry.languageCode, effSpeed, effPitch, effVol, onDone)
                    }
                } else {
                    usedFallback = true
                    onStatus("Add ${entry.engine.label} API key for live preview — playing device sample")
                    speakWithSystem(text, entry.languageCode, effSpeed, effPitch, effVol, onDone)
                }
            }
        }
    }

    private fun resolveLanguage(text: String, entry: VoiceEntry?): String {
        if (studio.autoLanguage && Regex("""[\u0900-\u097F]""").containsMatchIn(text)) return "hi-IN"
        return entry?.languageCode ?: studio.defaultLanguage
    }

    private fun speakBackup(text: String, langCode: String, speed: Float, pitch: Float, volume: Float, onDone: () -> Unit) {
        val backup = VoiceCatalog.findById(studio.backupVoiceId)
        when {
            backup?.engine == VoiceEngineType.KOKORO && kokoroReady -> {
                speakingWithKokoro = true
                measurable = true
                activeVoiceLabel = backup.displayName
                Kokoro.speak(app, text, backup.speakerId, speed, onDone) { speakWithSystem(text, langCode, speed, pitch, volume, onDone) }
            }
            backup?.engine == VoiceEngineType.PIPER_SHERPA && PiperTts.isInstalled(app, backup.modelId) -> {
                speakingWithPiper = true
                measurable = true
                activeVoiceLabel = backup.displayName
                PiperTts.speak(app, backup.modelId, text, backup.speakerId, speed, pitch, volume, onDone) {
                    speakWithSystem(text, langCode, speed, pitch, volume, onDone)
                }
            }
            else -> speakWithSystem(text, backup?.languageCode ?: langCode, speed, pitch, volume, onDone)
        }
    }

    private fun speakLocally(text: String, langCode: String, speed: Float, pitch: Float, volume: Float, onDone: () -> Unit) {
        if (offlineOnly) { speak(text, onDone); return }
        // Prefer installed offline Sherpa-ONNX Piper Hindi model for Hindi utterances before Device TTS.
        val preferredPiper = VoiceCatalog.findById(studio.defaultVoiceId)
            ?.takeIf { it.engine == VoiceEngineType.PIPER_SHERPA && PiperTts.isInstalled(app, it.modelId) }
            ?: VoiceCatalog.ALL_VOICES.firstOrNull { it.engine == VoiceEngineType.PIPER_SHERPA && PiperTts.isInstalled(app, it.modelId) }
        if (langCode.startsWith("hi") && preferredPiper != null && settings.voiceEngine != "system") {
            speakingWithPiper = true
            measurable = true
            activeVoiceLabel = studio.customNameFor(preferredPiper.id) ?: preferredPiper.displayName
            PiperTts.speak(app, preferredPiper.modelId, text, preferredPiper.speakerId, speed, pitch, volume, onDone) {
                usedFallback = true
                speakWithSystem(text, langCode, speed, pitch, volume, onDone)
            }
            return
        }
        if (kokoroReady && settings.voiceEngine != "system") {
            measurable = true
            speakingWithKokoro = true
            activeVoiceLabel = "Kokoro"
            Kokoro.speak(app, text, settings.kokoroSpeaker, speed, onDone) {
                usedFallback = true
                speakWithSystem(text, langCode, speed, pitch, volume, onDone)
            }
        } else {
            speakWithSystem(text, langCode, speed, pitch, volume, onDone)
        }
    }

    private fun speakWithSystem(text: String, langCode: String, speed: Float, pitch: Float, volume: Float, onDone: () -> Unit) {
        usedSystem = true
        speakingWithKokoro = false
        speakingWithPiper = false
        speakingWithSystem = true
        measurable = false
        activeVoiceLabel = "Device TTS ($langCode)"
        system.locale = Locale.forLanguageTag(langCode)
        system.pitch = pitch
        system.speechRate = speed
        system.volume = volume
        system.speak(text, onDone)
    }

    fun prepare(text: String) {
        if (cloudConfig() == null && kokoroReady && settings.voiceEngine == "kokoro") {
            Kokoro.prepare(app, text, settings.kokoroSpeaker, studio.effectiveSpeed())
        }
    }

    fun warmUp() { if (usingKokoro) Kokoro.warmUp(app) }

    fun stop() {
        Kokoro.stop()
        if (usedCloud) cloud.stop()
        if (usedSystem) system.stop()
    }

    fun level(): Float? = if (measurable) AudioOut.level() else null

    fun shutdown() {
        stop()
        if (usedSystem) system.shutdown()
    }
}
