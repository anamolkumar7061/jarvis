package com.jarvis.assistant.voice

import android.content.Context
import com.jarvis.assistant.Settings
import org.json.JSONObject

/**
 * Persistent Voice Studio settings stored alongside app preferences.
 * Integrates seamlessly with [Settings.voiceEngine], [Settings.kokoroSpeaker], and [Settings.voiceSpeed].
 */
class VoiceStudioPrefs(private val context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("jarvis", Context.MODE_PRIVATE)
    private val settings = Settings(context.applicationContext)

    var defaultVoiceId: String
        get() = prefs.getString("vs_default_id", VoiceCatalog.DEFAULT_VOICE_ID) ?: VoiceCatalog.DEFAULT_VOICE_ID
        set(v) {
            prefs.edit().putString("vs_default_id", v).apply()
            // Keep legacy Settings fields synchronized so existing screens & Speaker stay consistent.
            VoiceCatalog.findById(v)?.let { entry ->
                when (entry.engine) {
                    VoiceEngineType.KOKORO -> {
                        settings.voiceEngine = "kokoro"
                        settings.kokoroSpeaker = entry.speakerId
                    }
                    VoiceEngineType.SYSTEM -> settings.voiceEngine = "system"
                    VoiceEngineType.CLOUD_GEMINI -> settings.voiceEngine = "gemini"
                    VoiceEngineType.CLOUD_OPENAI -> settings.voiceEngine = "openai"
                    VoiceEngineType.CLOUD_ELEVENLABS -> settings.voiceEngine = "elevenlabs"
                    VoiceEngineType.CLOUD_FISH -> settings.voiceEngine = "fish"
                    VoiceEngineType.CLOUD_CUSTOM -> settings.voiceEngine = "custom"
                    VoiceEngineType.PIPER_SHERPA -> settings.voiceEngine = "piper"
                }
            }
        }

    var backupVoiceId: String
        get() = prefs.getString("vs_backup_id", VoiceCatalog.DEFAULT_BACKUP_ID) ?: VoiceCatalog.DEFAULT_BACKUP_ID
        set(v) = prefs.edit().putString("vs_backup_id", v).apply()

    var speed: Float
        get() = settings.voiceSpeed.coerceIn(0.65f, 1.6f)
        set(v) { settings.voiceSpeed = v.coerceIn(0.65f, 1.6f) }

    var pitch: Float
        get() = prefs.getFloat("vs_pitch", DEFAULT_PITCH).coerceIn(0.75f, 1.25f)
        set(v) = prefs.edit().putFloat("vs_pitch", v.coerceIn(0.75f, 1.25f)).apply()

    var volume: Float
        get() = prefs.getFloat("vs_volume", 1.0f).coerceIn(0.2f, 1.0f)
        set(v) = prefs.edit().putFloat("vs_volume", v.coerceIn(0.2f, 1.0f)).apply()

    var pauseDurationMs: Int
        get() = prefs.getInt("vs_pause_ms", 260).coerceIn(100, 900)
        set(v) = prefs.edit().putInt("vs_pause_ms", v.coerceIn(100, 900)).apply()

    var defaultLanguage: String
        get() = prefs.getString("vs_default_lang", "hi-IN") ?: "hi-IN"
        set(v) = prefs.edit().putString("vs_default_lang", v).apply()

    var autoLanguage: Boolean
        get() = prefs.getBoolean("vs_auto_lang", true)
        set(v) = prefs.edit().putBoolean("vs_auto_lang", v).apply()

    var speakingMode: SpeakingMode
        get() = SpeakingMode.fromId(prefs.getString("vs_speaking_mode", SpeakingMode.COMMAND.id))
        set(v) = prefs.edit().putString("vs_speaking_mode", v.id).apply()

    /** Custom pronunciation overrides, one per line as `written=spoken`. */
    var pronunciationRules: String
        get() = prefs.getString("vs_pronunciation", DEFAULT_PRONUNCIATION).orEmpty()
        set(v) = prefs.edit().putString("vs_pronunciation", v.take(1500)).apply()

    fun customNameFor(voiceId: String): String? = runCatching {
        val o = JSONObject(prefs.getString("vs_names", "{}") ?: "{}")
        o.optString(voiceId).takeIf { it.isNotBlank() }
    }.getOrNull()

    fun setCustomName(voiceId: String, name: String) {
        val o = runCatching { JSONObject(prefs.getString("vs_names", "{}") ?: "{}") }.getOrDefault(JSONObject())
        val trimmed = name.trim().take(48)
        if (trimmed.isEmpty()) o.remove(voiceId) else o.put(voiceId, trimmed)
        prefs.edit().putString("vs_names", o.toString()).apply()
    }

    fun effectiveSpeed(base: Float = speed): Float =
        (base * speakingMode.speedMultiplier).coerceIn(0.65f, 1.6f)

    fun effectivePitch(base: Float = pitch): Float =
        (base + speakingMode.pitchOffset).coerceIn(0.75f, 1.25f)

    /** Applies user pronunciation rules safely without altering code or punctuation structure. */
    fun formatTextForSpeech(raw: String, langCode: String): String {
        var text = raw.trim()
        pronunciationRules.lineSequence().forEach { line ->
            val parts = line.split("=", limit = 2)
            if (parts.size == 2) {
                val from = parts[0].trim()
                val to = parts[1].trim()
                if (from.isNotEmpty() && to.isNotEmpty()) {
                    text = text.replace(Regex("\\b${Regex.escape(from)}\\b", RegexOption.IGNORE_CASE), to)
                }
            }
        }
        // Subtle Hindi pronunciation smoothness for "Jarvis" when speaking pure Devanagari models.
        if (langCode.startsWith("hi") && !text.contains("जार्विस") && Regex("""[\u0900-\u097F]""").containsMatchIn(text)) {
            text = text.replace(Regex("""\bJarvis\b""", RegexOption.IGNORE_CASE), "जार्विस")
        }
        return text
    }

    fun resetToDefaults() {
        defaultVoiceId = VoiceCatalog.DEFAULT_VOICE_ID
        backupVoiceId = VoiceCatalog.DEFAULT_BACKUP_ID
        speed = DEFAULT_SPEED
        pitch = DEFAULT_PITCH
        volume = 1.0f
        pauseDurationMs = 260
        defaultLanguage = "hi-IN"
        autoLanguage = true
        speakingMode = SpeakingMode.COMMAND
        pronunciationRules = DEFAULT_PRONUNCIATION
    }

    companion object {
        const val DEFAULT_SPEED = 1.06f // Medium to slightly fast, crisp authoritative cadence
        const val DEFAULT_PITCH = 0.92f // Naturally deep without artificial distortion
        const val DEFAULT_PRONUNCIATION = "AI=A I\nAPI=A P I\nUI=U I"
    }
}
