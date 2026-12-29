package com.jarvis.assistant.voice

import android.content.Context
import com.jarvis.assistant.CLOUD_VOICES
import com.jarvis.assistant.Settings
import com.jarvis.assistant.ai.AiMode
import com.jarvis.assistant.ai.Endpoints
import com.jarvis.assistant.persona.ReplyLanguage

interface VoiceEngine {
    /** Speak [text], replacing anything currently being said. [onDone] runs on the main thread. */
    fun speak(text: String, onDone: () -> Unit)
    fun shutdown()
}

/**
 * The voice Jarvis talks with: Piper Hindi, Kokoro, a cloud voice or Android's built-in voice. Settings are read on
 * every call. If a cloud voice fails (no internet, bad key), that sentence is spoken locally instead, so Jarvis never
 * goes silent. In Hindi mode a downloaded Piper Hindi voice is preferred because Kokoro only speaks English.
 */
class Speaker(context: Context, private val offlineOnly: Boolean = false) {
    private val app = context.applicationContext
    private val settings = Settings(app)
    private val system by lazy { SystemVoice(app) }
    private val cloud by lazy { CloudVoice() }
    private var usedSystem = false
    private var speakingWithSystem = false
    private var speakingWithKokoro = false
    private var speakingWithPiper = false
    val playbackFailed get() = (speakingWithSystem && system.playbackFailed) ||
        (speakingWithKokoro && Kokoro.lastError != null) || (speakingWithPiper && PiperTts.lastError != null)
    val canSpeakOffline get() = nativeReady
    private var usedCloud = false
    private var configurationError: String? = null
    /** Whether the current speech can report its loudness (everything except Android's voice). */
    @Volatile private var measurable = false

    /** Called after switching assistant profiles so the newly selected voice is ready on the next reply. */
    fun profileChanged() {
        if (settings.voiceEngine == PiperTts.ENGINE) PiperTts.warmUp(app, settings.piperVoiceId)
        else if (settings.voiceEngine == "kokoro") Kokoro.warmUp(app)
    }

    val usingKokoro get() = settings.voiceEngine == "kokoro" && kokoroReady
    val usingPiper get() = piperWanted && piperReady

    private val kokoroReady get() = Kokoro.isInstalled(app) && !Kokoro.failed
    private val piperReady get() = PiperTts.isReady(app, settings.piperVoiceId)

    /** Piper speaks when it is selected, or whenever Hindi replies are wanted and a Piper voice is installed. */
    private val piperWanted get() = settings.voiceEngine == PiperTts.ENGINE ||
        (settings.speechLanguage == "hi" && settings.voiceEngine != "system")

    /** True when an on-device neural voice can say the current reply language. */
    private val nativeReady get() = if (piperWanted) piperReady else kokoroReady

    /** The cloud voice's settings, or null if a cloud voice isn't selected or has no key yet. */
    private fun cloudConfig() = CLOUD_VOICES.firstOrNull { it.id == settings.voiceEngine }?.let { preset ->
        settings.cloudVoice(preset.id).takeIf { !preset.needsKey || it.apiKey.isNotBlank() }
    }

    /** The last problem with the chosen voice, for Settings. */
    val lastError: String?
        get() = configurationError ?: when {
            piperWanted && settings.voiceEngine == PiperTts.ENGINE && !piperReady -> PiperTts.lastError
            cloudConfig() != null || settings.voiceEngine in CLOUD_VOICES.map { it.id } -> cloud.lastError
            else -> Kokoro.lastError ?: PiperTts.lastError
        }

    fun speak(text: String, onDone: () -> Unit = {}) {
        val config = cloudConfig()
        configurationError = null
        speakingWithSystem = false
        speakingWithKokoro = false
        speakingWithPiper = false
        if (offlineOnly) {
            if (nativeReady) speakNative(text, onDone)
            else android.os.Handler(android.os.Looper.getMainLooper()).post(onDone)
        } else if (settings.aiMode == AiMode.OFFLINE) {
            // No cloud voice offline, but never silence either: an on-device voice, or Android's own voice.
            speakLocally(text, onDone)
        } else if (config != null && Endpoints.secure(config.baseUrl)) {
            usedCloud = true
            measurable = true
            cloud.speak(config, text, settings.voiceSpeed, onDone) { speakLocally(text, onDone) }
        } else {
            if (config != null) configurationError = "Update the voice server address to use HTTPS."
            speakLocally(text, onDone)
        }
    }

    private fun speakLocally(text: String, onDone: () -> Unit) {
        if (offlineOnly) { speak(text, onDone); return }
        val engine = settings.voiceEngine
        when {
            // Explicit Piper selection, or Hindi mode where Kokoro (English only) cannot pronounce the reply.
            piperWanted && piperReady -> speakNative(text, onDone) { speakWithSystem(text, onDone) }
            piperWanted -> {
                if (engine == PiperTts.ENGINE) configurationError = "Download the selected Piper Hindi voice in Settings."
                speakWithSystem(text, onDone)
            }
            kokoroReady && engine != "system" -> speakNative(text, onDone) { speakWithSystem(text, onDone) }
            else -> speakWithSystem(text, onDone)
        }
    }

    private fun speakNative(text: String, onDone: () -> Unit, onFailed: (() -> Unit)? = null) {
        measurable = true
        if (piperWanted && piperReady) {
            speakingWithPiper = true
            speakingWithKokoro = false
            PiperTts.speak(app, text, settings.piperVoiceId, settings.voiceSpeed, onDone, onFailed)
        } else if (kokoroReady && !piperWanted) {
            speakingWithKokoro = true
            speakingWithPiper = false
            Kokoro.speak(app, text, settings.kokoroSpeaker, settings.voiceSpeed, onDone, onFailed)
        } else {
            onFailed?.invoke() ?: onDone()
        }
    }

    private fun speakWithSystem(text: String, onDone: () -> Unit) {
        usedSystem = true
        speakingWithKokoro = false
        speakingWithPiper = false
        speakingWithSystem = true
        measurable = false
        // Hindi replies are read with a Hindi voice when the phone has one; English replies keep an English voice.
        system.locale = java.util.Locale.forLanguageTag(ReplyLanguage.voiceTag(settings.speechLanguage))
        system.speak(text, onDone)
    }

    /**
     * Says that [text] will be spoken straight after the current speech, so the voice can make it
     * meanwhile. Used by Kokoro and Piper.
     */
    fun prepare(text: String) {
        if (cloudConfig() != null) return
        if (piperWanted && piperReady) {
            PiperTts.prepare(app, text, settings.piperVoiceId, settings.voiceSpeed)
        } else if (kokoroReady && settings.voiceEngine != "system" && !piperWanted) {
            Kokoro.prepare(app, text, settings.kokoroSpeaker, settings.voiceSpeed)
        }
    }

    /** Load the voice now so the next reply starts without delay. */
    fun warmUp() {
        when {
            piperWanted && piperReady -> PiperTts.warmUp(app, settings.piperVoiceId)
            usingKokoro -> Kokoro.warmUp(app)
        }
    }

    fun stop() {
        Kokoro.stop() // stops the shared speaker output, whichever voice is using it
        if (usedCloud) cloud.stop()
        if (usedSystem) system.stop()
    }

    /** Loudness of the speech playing now (0..1), or null if this voice can't tell. */
    fun level(): Float? = if (measurable) AudioOut.level() else null

    fun shutdown() {
        stop()
        if (usedSystem) system.shutdown()
    }
}
