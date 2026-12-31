package com.jarvis.assistant.voice

/** Underlying real TTS engine backing a [VoiceEntry]. */
enum class VoiceEngineType(val label: String, val isOfflineCapable: Boolean) {
    PIPER_SHERPA("Sherpa-ONNX (Piper)", true),
    KOKORO("Kokoro Neural", true),
    SYSTEM("Device TTS", true),
    CLOUD_GEMINI("Google Gemini", false),
    CLOUD_OPENAI("OpenAI", false),
    CLOUD_ELEVENLABS("ElevenLabs", false),
    CLOUD_FISH("Fish Audio", false),
    CLOUD_CUSTOM("Custom OpenAI API", false),
}

enum class VoiceGender(val label: String) {
    MALE("Male"),
    FEMALE("Female"),
}

enum class VoiceStyle(val label: String) {
    COMMAND("Command"),
    AUTHORITY("Authority"),
    PROFESSIONAL("Professional"),
    CONVERSATIONAL("Conversational"),
    CALM("Calm"),
    NEWS("News"),
    NARRATOR("Narrator"),
    FRIENDLY("Friendly"),
    ENERGETIC("Energetic"),
    EXECUTIVE("Executive"),
    SOFT("Soft"),
}

enum class SpeakingMode(val id: String, val label: String, val speedMultiplier: Float, val pitchOffset: Float, val pauseMs: Int) {
    COMMAND("command", "Command Mode", 1.06f, -0.05f, 180),
    NORMAL("normal", "Normal Mode", 1.00f, 0.00f, 280),
    PROFESSIONAL("professional", "Professional Mode", 0.98f, -0.02f, 300),
    FRIENDLY("friendly", "Friendly Mode", 1.02f, +0.03f, 240),
    NARRATION("narration", "Narration Mode", 0.92f, -0.04f, 400);

    companion object {
        fun fromId(id: String?): SpeakingMode = entries.firstOrNull { it.id == id } ?: COMMAND
    }
}

/**
 * One real, selectable voice profile backed by an actual local or cloud TTS engine.
 * Every downloadable model points to an official Sherpa-ONNX release archive.
 */
data class VoiceEntry(
    val id: String,
    val displayName: String,
    val styleTitle: String,
    val engine: VoiceEngineType,
    val languageCode: String,
    val languageLabel: String,
    val accent: String,
    val gender: VoiceGender,
    val style: VoiceStyle,
    val modelId: String,
    val speakerId: Int = 0,
    val cloudVoiceName: String = "",
    val downloadUrl: String? = null,
    val estimatedSizeMb: Int = 0,
    val sha256: String? = null,
    val recommended: Boolean = false,
    val supportsPitch: Boolean = true,
    val supportsVolume: Boolean = true,
    val supportsPause: Boolean = true,
    val description: String = "",
    val compatibilityNote: String = "Compatible with ARM64 / Android 8.0+",
) {
    val isDownloadable: Boolean get() = downloadUrl != null && engine.isOfflineCapable
    val isOffline: Boolean get() = engine.isOfflineCapable
    val isCloud: Boolean get() = !engine.isOfflineCapable
}

object VoiceCatalog {
    const val DEFAULT_VOICE_ID = "hi_in_pratham_command"
    const val DEFAULT_BACKUP_ID = "system_hi_in"
    const val SAMPLE_HINDI = "नमस्ते अनमोल, मैं Jarvis हूँ। आपका AI Assistant तैयार है। बताइए, आज आपको क्या काम करवाना है?"
    const val SAMPLE_ENGLISH = "Hello Anamol, I am Jarvis. Your AI assistant is ready. What would you like me to do today?"

    private const val SHERPA_BASE = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models"

    const val PIPER_HI_PRATHAM_MODEL = "vits-piper-hi_IN-pratham-medium"
    const val PIPER_HI_ROHAN_MODEL = "vits-piper-hi_IN-rohan-medium"
    const val PIPER_HI_PRIYAMVADA_MODEL = "vits-piper-hi_IN-priyamvada-medium"
    const val KOKORO_EN_MODEL = "kokoro"

    /**
     * Real voice library covering 10 male archetypes and 7 female archetypes across
     * Hindi (India), English (India), English (US), and English (UK).
     */
    val ALL_VOICES: List<VoiceEntry> = listOf(
        // ---- MALE VOICES (10 distinct archetypes) ----
        VoiceEntry(
            id = DEFAULT_VOICE_ID,
            displayName = "Jarvis · Pratham (Command)",
            styleTitle = "Deep Command Voice",
            engine = VoiceEngineType.PIPER_SHERPA,
            languageCode = "hi-IN",
            languageLabel = "Hindi (India)",
            accent = "Indian Hindi",
            gender = VoiceGender.MALE,
            style = VoiceStyle.COMMAND,
            modelId = PIPER_HI_PRATHAM_MODEL,
            downloadUrl = "$SHERPA_BASE/$PIPER_HI_PRATHAM_MODEL.tar.bz2",
            estimatedSizeMb = 63,
            recommended = true,
            description = "Default Jarvis voice: deep, confident, authoritative Hindi male delivery tuned for crisp command responses.",
            compatibilityNote = "Offline Sherpa-ONNX Piper VITS · ~120 MB RAM when loaded",
        ),
        VoiceEntry(
            id = "hi_in_pratham_authority",
            displayName = "Pratham · Authority",
            styleTitle = "Bold Authority Voice",
            engine = VoiceEngineType.PIPER_SHERPA,
            languageCode = "hi-IN",
            languageLabel = "Hindi (India)",
            accent = "Indian Hindi",
            gender = VoiceGender.MALE,
            style = VoiceStyle.AUTHORITY,
            modelId = PIPER_HI_PRATHAM_MODEL,
            downloadUrl = "$SHERPA_BASE/$PIPER_HI_PRATHAM_MODEL.tar.bz2",
            estimatedSizeMb = 63,
            recommended = true,
            description = "Slightly deeper pitch and brisk cadence for decisive executive briefings in Hindi.",
            compatibilityNote = "Shares offline model with Jarvis · Pratham (no extra download)",
        ),
        VoiceEntry(
            id = "hi_in_rohan_professional",
            displayName = "Rohan · Professional",
            styleTitle = "Professional Assistant",
            engine = VoiceEngineType.PIPER_SHERPA,
            languageCode = "hi-IN",
            languageLabel = "Hindi (India)",
            accent = "Indian Hindi",
            gender = VoiceGender.MALE,
            style = VoiceStyle.PROFESSIONAL,
            modelId = PIPER_HI_ROHAN_MODEL,
            downloadUrl = "$SHERPA_BASE/$PIPER_HI_ROHAN_MODEL.tar.bz2",
            estimatedSizeMb = 63,
            recommended = true,
            description = "Clear, balanced, natural Hindi male voice suited for everyday productivity and Hinglish terms.",
            compatibilityNote = "Offline Sherpa-ONNX Piper VITS · ~120 MB RAM when loaded",
        ),
        VoiceEntry(
            id = "hi_in_rohan_conversational",
            displayName = "Rohan · Conversational",
            styleTitle = "Natural Conversational Voice",
            engine = VoiceEngineType.PIPER_SHERPA,
            languageCode = "hi-IN",
            languageLabel = "Hindi (India)",
            accent = "Indian Hindi",
            gender = VoiceGender.MALE,
            style = VoiceStyle.CONVERSATIONAL,
            modelId = PIPER_HI_ROHAN_MODEL,
            downloadUrl = "$SHERPA_BASE/$PIPER_HI_ROHAN_MODEL.tar.bz2",
            estimatedSizeMb = 63,
            description = "Relaxed, smooth Hindi pacing ideal for longer conversations and follow-ups.",
            compatibilityNote = "Shares offline model with Rohan · Professional",
        ),
        VoiceEntry(
            id = "en_gb_george_calm",
            displayName = "George · Calm Intellect",
            styleTitle = "Calm Intelligent Voice",
            engine = VoiceEngineType.KOKORO,
            languageCode = "en-GB",
            languageLabel = "English (UK)",
            accent = "British Male",
            gender = VoiceGender.MALE,
            style = VoiceStyle.CALM,
            modelId = KOKORO_EN_MODEL,
            speakerId = 9,
            downloadUrl = Kokoro.MODEL_URL,
            estimatedSizeMb = 100,
            recommended = true,
            description = "Classic composed British AI voice powered by Kokoro-82M neural synthesis.",
            compatibilityNote = "Offline Kokoro ONNX · ~250 MB RAM when loaded (English only)",
        ),
        VoiceEntry(
            id = "en_gb_lewis_news",
            displayName = "Lewis · News Presenter",
            styleTitle = "News Presenter Voice",
            engine = VoiceEngineType.KOKORO,
            languageCode = "en-GB",
            languageLabel = "English (UK)",
            accent = "British Male",
            gender = VoiceGender.MALE,
            style = VoiceStyle.NEWS,
            modelId = KOKORO_EN_MODEL,
            speakerId = 10,
            downloadUrl = Kokoro.MODEL_URL,
            estimatedSizeMb = 100,
            description = "Crisp broadcast diction for summaries, briefings, and structured updates.",
            compatibilityNote = "Shares Kokoro offline model (English only)",
        ),
        VoiceEntry(
            id = "en_us_adam_narrator",
            displayName = "Adam · Narrator",
            styleTitle = "Cinematic Narrator",
            engine = VoiceEngineType.KOKORO,
            languageCode = "en-US",
            languageLabel = "English (US)",
            accent = "American Male",
            gender = VoiceGender.MALE,
            style = VoiceStyle.NARRATOR,
            modelId = KOKORO_EN_MODEL,
            speakerId = 5,
            downloadUrl = Kokoro.MODEL_URL,
            estimatedSizeMb = 100,
            description = "Warm, resonant storytelling tone for reading articles and long explanations.",
            compatibilityNote = "Shares Kokoro offline model (English only)",
        ),
        VoiceEntry(
            id = "en_us_michael_friendly",
            displayName = "Michael · Friendly",
            styleTitle = "Friendly Assistant",
            engine = VoiceEngineType.KOKORO,
            languageCode = "en-US",
            languageLabel = "English (US)",
            accent = "American Male",
            gender = VoiceGender.MALE,
            style = VoiceStyle.FRIENDLY,
            modelId = KOKORO_EN_MODEL,
            speakerId = 6,
            downloadUrl = Kokoro.MODEL_URL,
            estimatedSizeMb = 100,
            description = "Approachable, clear everyday American English assistant voice.",
            compatibilityNote = "Shares Kokoro offline model (English only)",
        ),
        VoiceEntry(
            id = "cloud_gemini_puck_energetic",
            displayName = "Puck · Energetic (Gemini)",
            styleTitle = "Energetic Voice",
            engine = VoiceEngineType.CLOUD_GEMINI,
            languageCode = "hi-IN",
            languageLabel = "Hindi & English (Multi)",
            accent = "Multilingual",
            gender = VoiceGender.MALE,
            style = VoiceStyle.ENERGETIC,
            modelId = "cloud_gemini",
            cloudVoiceName = "Puck",
            supportsPitch = false,
            description = "Upbeat multilingual voice supporting Hindi, Hinglish, and English via Google Gemini.",
            compatibilityNote = "Requires internet & Gemini API key",
        ),
        VoiceEntry(
            id = "cloud_gemini_charon_executive",
            displayName = "Charon · Executive (Gemini)",
            styleTitle = "Mature Executive Voice",
            engine = VoiceEngineType.CLOUD_GEMINI,
            languageCode = "hi-IN",
            languageLabel = "Hindi & English (Multi)",
            accent = "Multilingual",
            gender = VoiceGender.MALE,
            style = VoiceStyle.EXECUTIVE,
            modelId = "cloud_gemini",
            cloudVoiceName = "Charon",
            recommended = true,
            supportsPitch = false,
            description = "Rich, mature, deep executive Hindi & English voice with zero local storage required.",
            compatibilityNote = "Requires internet & Gemini API key",
        ),

        // ---- FEMALE VOICES (7 distinct archetypes) ----
        VoiceEntry(
            id = "hi_in_priyamvada_professional",
            displayName = "Priyamvada · Professional",
            styleTitle = "Professional Assistant",
            engine = VoiceEngineType.PIPER_SHERPA,
            languageCode = "hi-IN",
            languageLabel = "Hindi (India)",
            accent = "Indian Hindi",
            gender = VoiceGender.FEMALE,
            style = VoiceStyle.PROFESSIONAL,
            modelId = PIPER_HI_PRIYAMVADA_MODEL,
            downloadUrl = "$SHERPA_BASE/$PIPER_HI_PRIYAMVADA_MODEL.tar.bz2",
            estimatedSizeMb = 63,
            recommended = true,
            description = "Clear, articulate Hindi female voice ideal for professional assistance and notifications.",
            compatibilityNote = "Offline Sherpa-ONNX Piper VITS · ~120 MB RAM when loaded",
        ),
        VoiceEntry(
            id = "hi_in_priyamvada_calm",
            displayName = "Priyamvada · Deep Calm",
            styleTitle = "Deep Calm Voice",
            engine = VoiceEngineType.PIPER_SHERPA,
            languageCode = "hi-IN",
            languageLabel = "Hindi (India)",
            accent = "Indian Hindi",
            gender = VoiceGender.FEMALE,
            style = VoiceStyle.CALM,
            modelId = PIPER_HI_PRIYAMVADA_MODEL,
            downloadUrl = "$SHERPA_BASE/$PIPER_HI_PRIYAMVADA_MODEL.tar.bz2",
            estimatedSizeMb = 63,
            description = "Composed, lower-pitched Hindi female tone for focused work and night-time replies.",
            compatibilityNote = "Shares offline model with Priyamvada · Professional",
        ),
        VoiceEntry(
            id = "en_gb_emma_conversational",
            displayName = "Emma · Conversational",
            styleTitle = "Natural Conversational Voice",
            engine = VoiceEngineType.KOKORO,
            languageCode = "en-GB",
            languageLabel = "English (UK)",
            accent = "British Female",
            gender = VoiceGender.FEMALE,
            style = VoiceStyle.CONVERSATIONAL,
            modelId = KOKORO_EN_MODEL,
            speakerId = 7,
            downloadUrl = Kokoro.MODEL_URL,
            estimatedSizeMb = 100,
            description = "Natural British female voice with smooth phrasing for English replies.",
            compatibilityNote = "Shares Kokoro offline model (English only)",
        ),
        VoiceEntry(
            id = "en_us_bella_confident",
            displayName = "Bella · Confident",
            styleTitle = "Confident Presenter",
            engine = VoiceEngineType.KOKORO,
            languageCode = "en-US",
            languageLabel = "English (US)",
            accent = "American Female",
            gender = VoiceGender.FEMALE,
            style = VoiceStyle.AUTHORITY,
            modelId = KOKORO_EN_MODEL,
            speakerId = 1,
            downloadUrl = Kokoro.MODEL_URL,
            estimatedSizeMb = 100,
            description = "Polished, confident presenter voice for concise task updates.",
            compatibilityNote = "Shares Kokoro offline model (English only)",
        ),
        VoiceEntry(
            id = "en_us_sarah_friendly",
            displayName = "Sarah · Friendly",
            styleTitle = "Friendly Assistant",
            engine = VoiceEngineType.KOKORO,
            languageCode = "en-US",
            languageLabel = "English (US)",
            accent = "American Female",
            gender = VoiceGender.FEMALE,
            style = VoiceStyle.FRIENDLY,
            modelId = KOKORO_EN_MODEL,
            speakerId = 3,
            downloadUrl = Kokoro.MODEL_URL,
            estimatedSizeMb = 100,
            description = "Warm and clear voice designed for approachable daily assistance.",
            compatibilityNote = "Shares Kokoro offline model (English only)",
        ),
        VoiceEntry(
            id = "cloud_gemini_kore_news",
            displayName = "Kore · News (Gemini)",
            styleTitle = "News Presenter Voice",
            engine = VoiceEngineType.CLOUD_GEMINI,
            languageCode = "hi-IN",
            languageLabel = "Hindi & English (Multi)",
            accent = "Multilingual",
            gender = VoiceGender.FEMALE,
            style = VoiceStyle.NEWS,
            modelId = "cloud_gemini",
            cloudVoiceName = "Kore",
            supportsPitch = false,
            description = "Studio-quality Hindi & English presenter voice powered by Google Gemini.",
            compatibilityNote = "Requires internet & Gemini API key",
        ),
        VoiceEntry(
            id = "en_gb_isabella_soft",
            displayName = "Isabella · Soft Intellect",
            styleTitle = "Soft Intelligent Voice",
            engine = VoiceEngineType.KOKORO,
            languageCode = "en-GB",
            languageLabel = "English (UK)",
            accent = "British Female",
            gender = VoiceGender.FEMALE,
            style = VoiceStyle.SOFT,
            modelId = KOKORO_EN_MODEL,
            speakerId = 8,
            downloadUrl = Kokoro.MODEL_URL,
            estimatedSizeMb = 100,
            description = "Gentle, thoughtful British tone for quiet reading and calm answers.",
            compatibilityNote = "Shares Kokoro offline model (English only)",
        ),

        // ---- BUILT-IN ZERO-DOWNLOAD DEVICE VOICES (Instant Preview & Offline Fallback) ----
        VoiceEntry(
            id = "system_hi_in",
            displayName = "Device Hindi (India)",
            styleTitle = "Built-in Offline Hindi",
            engine = VoiceEngineType.SYSTEM,
            languageCode = "hi-IN",
            languageLabel = "Hindi (India)",
            accent = "Device Voice",
            gender = VoiceGender.MALE,
            style = VoiceStyle.PROFESSIONAL,
            modelId = "system_hi_in",
            recommended = true,
            description = "Uses Android's built-in Hindi speech engine instantly with zero download and full pitch/speed control.",
            compatibilityNote = "Requires Hindi voice data installed in Android Text-to-Speech settings",
        ),
        VoiceEntry(
            id = "system_en_in",
            displayName = "Device English (India)",
            styleTitle = "Built-in Indian English",
            engine = VoiceEngineType.SYSTEM,
            languageCode = "en-IN",
            languageLabel = "English (India)",
            accent = "Indian English",
            gender = VoiceGender.MALE,
            style = VoiceStyle.CONVERSATIONAL,
            modelId = "system_en_in",
            description = "Uses Android's built-in English (India) speech engine instantly with zero download.",
            compatibilityNote = "Built into Android TTS",
        ),
        VoiceEntry(
            id = "cloud_openai_onyx",
            displayName = "Onyx · Deep (OpenAI)",
            styleTitle = "Deep Command Voice",
            engine = VoiceEngineType.CLOUD_OPENAI,
            languageCode = "hi-IN",
            languageLabel = "Hindi & English (Multi)",
            accent = "Multilingual",
            gender = VoiceGender.MALE,
            style = VoiceStyle.COMMAND,
            modelId = "cloud_openai",
            cloudVoiceName = "onyx",
            supportsPitch = false,
            description = "Deep, smooth studio voice via OpenAI gpt-4o-mini-tts supporting Hindi and English.",
            compatibilityNote = "Requires internet & OpenAI API key",
        ),
    )

    fun findById(id: String?): VoiceEntry? = ALL_VOICES.firstOrNull { it.id == id }
    fun defaultVoice(): VoiceEntry = findById(DEFAULT_VOICE_ID) ?: ALL_VOICES.first()
    fun downloadableModels(): List<VoiceEntry> = ALL_VOICES.filter { it.isDownloadable }.distinctBy { it.modelId }

    fun filter(
        query: String = "",
        language: String = "All",
        gender: VoiceGender? = null,
        style: String = "All",
        recommendedOnly: Boolean = false,
    ): List<VoiceEntry> {
        val q = query.trim().lowercase()
        return ALL_VOICES.filter { v ->
            val matchQuery = q.isEmpty() ||
                v.displayName.lowercase().contains(q) ||
                v.styleTitle.lowercase().contains(q) ||
                v.languageLabel.lowercase().contains(q) ||
                v.engine.label.lowercase().contains(q) ||
                v.description.lowercase().contains(q)
            val matchLang = when (language) {
                "All" -> true
                "hi-IN" -> v.languageCode == "hi-IN"
                "en-IN" -> v.languageCode == "en-IN"
                "en-US" -> v.languageCode == "en-US"
                "en-GB" -> v.languageCode == "en-GB"
                else -> true
            }
            val matchGender = gender == null || v.gender == gender
            val matchStyle = style == "All" || v.style.label.equals(style, ignoreCase = true)
            val matchRec = !recommendedOnly || v.recommended
            matchQuery && matchLang && matchGender && matchStyle && matchRec
        }
    }
}
