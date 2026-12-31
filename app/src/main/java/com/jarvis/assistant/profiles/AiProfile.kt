package com.jarvis.assistant.profiles

import com.jarvis.assistant.orb.OrbConfig
import com.jarvis.assistant.persona.PersonalityConfig
import com.jarvis.assistant.voice.VoiceCatalog
import org.json.JSONObject
import java.util.UUID

/** Built-in AI logo identifiers drawn as crisp tinted vectors inside avatar badges. */
enum class BuiltInLogo(val id: String, val displayName: String) {
    JARVIS("jarvis", "Jarvis Crest"),
    ORB("orb", "Core Orb"),
    SPARK("spark", "Intelligence"),
    BOLT("bolt", "Command"),
    WAVE("wave", "Acoustic"),
    SHIELD("shield", "Sentinel"),
    NEURAL("neural", "Neural"),
    MEMORY("memory", "Memory Core"),
    DEVICE("device", "System");

    companion object {
        fun fromId(id: String?): BuiltInLogo = entries.firstOrNull { it.id == id } ?: ORB
    }
}

/** Whether a profile's avatar uses a built-in tinted icon or a user-picked private image file. */
enum class LogoType(val id: String) {
    BUILTIN("builtin"),
    IMAGE("image");

    companion object {
        fun fromId(id: String?): LogoType = entries.firstOrNull { it.id == id } ?: BUILTIN
    }
}

/**
 * A complete customizable AI Assistant identity profile.
 * Switching profiles updates the assistant name, personality, language, voice, AI model,
 * avatar/logo, greeting, custom system instructions, and Orb appearance together.
 */
data class AiProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val tagline: String = "",
    val personalityStyle: String = PersonalityConfig.STYLE_BALANCED,
    val language: String = PersonalityConfig.LANG_AUTO,
    val voiceId: String = VoiceCatalog.DEFAULT_VOICE_ID,
    /** Saved [com.jarvis.assistant.ModelProfile.id], or blank to follow the global primary model. */
    val modelId: String = "",
    val greeting: String = "",
    val systemInstructions: String = "",
    val logoType: LogoType = LogoType.BUILTIN,
    val logoIcon: BuiltInLogo = BuiltInLogo.ORB,
    /** Private filename inside `filesDir/avatars/` when [logoType] == [LogoType.IMAGE]. */
    val logoImagePath: String = "",
    val logoBgHex: String = "#111111",
    val logoIconHex: String = "#E4E4E7",
    /** 0.55f .. 1.0f icon/avatar scale inside its circular badge. */
    val logoSizeScale: Float = 0.72f,
    val orbConfig: OrbConfig = OrbConfig.SILVER_BLACK,
    val isDefault: Boolean = false,
) {
    fun personalityConfig(): PersonalityConfig = PersonalityConfig(
        assistantName = name.trim().ifBlank { "Jarvis" },
        responseLanguage = language,
        responseStyle = personalityStyle,
        customGreeting = greeting,
        instructions = systemInstructions,
    )

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name.trim().take(36).ifBlank { "Jarvis" })
        .put("tagline", tagline.trim().take(60))
        .put("style", personalityStyle)
        .put("lang", language)
        .put("voiceId", voiceId)
        .put("modelId", modelId)
        .put("greeting", greeting.trim().take(180))
        .put("instructions", systemInstructions.trim().take(800))
        .put("logoType", logoType.id)
        .put("logoIcon", logoIcon.id)
        .put("logoImage", logoImagePath)
        .put("logoBg", OrbConfig.normalizeHex(logoBgHex, "#111111"))
        .put("logoFg", OrbConfig.normalizeHex(logoIconHex, "#E4E4E7"))
        .put("logoSize", logoSizeScale.coerceIn(0.55f, 1.0f).toDouble())
        .put("orb", orbConfig.toJson())
        .put("default", isDefault)

    companion object {
        const val ID_JARVIS = "builtin_jarvis"
        const val ID_ULTRON = "builtin_ultron"
        const val ID_FRIDAY = "builtin_friday"

        val SUGGESTED_NAMES = listOf("Jarvis", "Ultron", "Friday", "Vision", "Nova", "Atlas")

        fun fromJson(o: JSONObject): AiProfile = AiProfile(
            id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
            name = o.optString("name", "Jarvis").trim().take(36).ifBlank { "Jarvis" },
            tagline = o.optString("tagline", ""),
            personalityStyle = o.optString("style", PersonalityConfig.STYLE_BALANCED),
            language = o.optString("lang", PersonalityConfig.LANG_AUTO),
            voiceId = o.optString("voiceId", VoiceCatalog.DEFAULT_VOICE_ID),
            modelId = o.optString("modelId", ""),
            greeting = o.optString("greeting", ""),
            systemInstructions = o.optString("instructions", ""),
            logoType = LogoType.fromId(o.optString("logoType")),
            logoIcon = BuiltInLogo.fromId(o.optString("logoIcon")),
            logoImagePath = o.optString("logoImage", ""),
            logoBgHex = OrbConfig.normalizeHex(o.optString("logoBg"), "#111111"),
            logoIconHex = OrbConfig.normalizeHex(o.optString("logoFg"), "#E4E4E7"),
            logoSizeScale = o.optDouble("logoSize", 0.72).toFloat().coerceIn(0.55f, 1.0f),
            orbConfig = OrbConfig.fromJson(o.optJSONObject("orb")),
            isDefault = o.optBoolean("default", false),
        )

        /** Three starter identities matching the requested Jarvis, Ultron, and Friday presets. */
        fun defaultPresets(): List<AiProfile> = listOf(
            AiProfile(
                id = ID_JARVIS,
                name = "Jarvis",
                tagline = "Professional Assistant",
                personalityStyle = PersonalityConfig.STYLE_BALANCED,
                language = PersonalityConfig.LANG_HI,
                voiceId = VoiceCatalog.DEFAULT_VOICE_ID,
                greeting = "नमस्ते, मैं Jarvis हूँ। आज मैं आपकी क्या मदद करूँ?",
                systemInstructions = "Speak with calm confidence and clarity. Understand Hindi, English, and Hinglish naturally. Keep simple answers concise and explain complex steps clearly.",
                logoType = LogoType.BUILTIN,
                logoIcon = BuiltInLogo.JARVIS,
                logoBgHex = "#050505",
                logoIconHex = "#E4E4E7",
                orbConfig = OrbConfig.SILVER_BLACK,
                isDefault = true,
            ),
            AiProfile(
                id = ID_ULTRON,
                name = "Ultron",
                tagline = "Technical Assistant",
                personalityStyle = PersonalityConfig.STYLE_CONCISE,
                language = PersonalityConfig.LANG_EN,
                voiceId = "system_en_in",
                greeting = "Ultron online. State your objective.",
                systemInstructions = "Be ultra-direct, analytical, and technically precise. Avoid fluff and focus on exact solutions.",
                logoType = LogoType.BUILTIN,
                logoIcon = BuiltInLogo.BOLT,
                logoBgHex = "#140A0A",
                logoIconHex = "#DC2626",
                orbConfig = OrbConfig.CRIMSON_GRAPHITE,
            ),
            AiProfile(
                id = ID_FRIDAY,
                name = "Friday",
                tagline = "Friendly Assistant",
                personalityStyle = PersonalityConfig.STYLE_FRIENDLY,
                language = PersonalityConfig.LANG_AUTO,
                voiceId = "hi_in_priyamvada_calm",
                greeting = "Hi there! I'm Friday. What are we working on today?",
                systemInstructions = "Be warm, approachable, and sharp. Help break down tasks cleanly in the user's preferred language.",
                logoType = LogoType.BUILTIN,
                logoIcon = BuiltInLogo.SPARK,
                logoBgHex = "#121024",
                logoIconHex = "#A78BFA",
                orbConfig = OrbConfig.VIOLET_BLUE,
            ),
        )
    }
}
