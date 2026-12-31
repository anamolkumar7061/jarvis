package com.jarvis.assistant.persona

import android.content.Context
import com.jarvis.assistant.Settings
import java.util.Locale

enum class LanguagePreference(val id: String, val label: String, val nativeLabel: String) {
    HINDI("hi", "Default Hindi", "हिन्दी (डिफ़ॉल्ट)"),
    ENGLISH("en", "English", "English"),
    HINGLISH("hinglish", "Hinglish", "Hinglish"),
    AUTO_DETECT("auto", "Auto Detect", "ऑटो डिटेक्ट"),
    CUSTOM("custom", "Custom", "कस्टम");

    companion object {
        fun fromId(id: String?): LanguagePreference = entries.firstOrNull { it.id == id } ?: HINDI
    }
}

/**
 * Persistent Hindi-first Language Preference Manager (v0.6.0).
 * Defaults to natural Indian Hindi (Devanagari) on first launch, switches dynamically
 * when the user writes/speaks English or Hinglish, preserves technical terms unchanged,
 * and keeps conversation language sticky unless the user changes it.
 */
object LanguageManager {
    private const val PREFS = "jarvis_language_v06"
    private const val KEY_MODE = "language_mode"
    private const val KEY_CUSTOM = "custom_language_note"
    private const val KEY_LAST_CONVO_LANG = "last_convo_lang"

    private val TECH_TERMS = "API, GitHub, Android, RAM, CPU, GPU, Python, Git, SQL, JSON, HTTP, HTTPS, USB, Wi-Fi, Bluetooth, APK, SDK, CLI"

    private val HINGLISH_MARKERS = setOf(
        "kya", "kaise", "kaisa", "kaisi", "kahan", "kab", "kyun", "mera", "meri", "mere",
        "tum", "aap", "mujhe", "mujko", "karo", "kardo", "kar", "kholo", "batao", "sunao",
        "banao", "band", "chalu", "nahi", "haan", "ji", "acha", "accha", "theek", "thik",
        "aaj", "kal", "abhi", "hai", "hain", "tha", "thi", "hoon", "hu", "ko", "ke", "ki",
        "se", "mein", "me", "par", "aur", "ya", "bahut", "thoda", "zaroori", "mausam", "suno",
    )

    fun getPreference(context: Context): LanguagePreference {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_MODE, null)
        return if (raw != null) LanguagePreference.fromId(raw) else LanguagePreference.HINDI
    }

    fun setPreference(context: Context, pref: LanguagePreference, customNote: String? = null) {
        val app = context.applicationContext
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_MODE, pref.id)
            .apply {
                if (customNote != null) putString(KEY_CUSTOM, customNote.trim().take(200))
            }
            .apply()
        val settings = Settings(app)
        settings.responseLanguage = pref.id
        settings.speechLanguage = if (pref == LanguagePreference.ENGLISH) "en" else "hi"
        if (customNote != null) settings.customLanguageNote = customNote
    }

    fun getCustomNote(context: Context): String =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_CUSTOM, "").orEmpty()

    fun getLastConversationLanguage(context: Context): LanguagePreference {
        val raw = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_LAST_CONVO_LANG, null)
        return LanguagePreference.fromId(raw)
    }

    fun recordConversationLanguage(context: Context, lang: LanguagePreference) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_LAST_CONVO_LANG, lang.id)
            .apply()
    }

    /** Detects whether [input] is primarily Hindi (Devanagari), Hinglish, or English. */
    fun detectInputLanguage(input: String): LanguagePreference {
        val clean = input.trim()
        if (clean.isEmpty()) return LanguagePreference.HINDI
        var devanagari = 0
        var latin = 0
        for (ch in clean) {
            when (ch.code) {
                in 0x0900..0x097F -> devanagari++
                in 'A'.code..'Z'.code, in 'a'.code..'z'.code -> latin++
            }
        }
        if (devanagari > 0 && devanagari * 2 >= latin) return LanguagePreference.HINDI
        if (devanagari > 0) return LanguagePreference.HINDI
        val words = clean.lowercase(Locale.ROOT)
            .split(Regex("""[^a-z0-9]+"""))
            .filter { it.isNotEmpty() }
        val markerHits = words.count { it in HINGLISH_MARKERS }
        if (markerHits >= 2 || (words.size in 1..4 && markerHits >= 1)) {
            return LanguagePreference.HINGLISH
        }
        return if (latin > 0) LanguagePreference.ENGLISH else LanguagePreference.HINDI
    }

    /**
     * Resolves the reply language for the current turn:
     * - Explicit English / Hinglish / Custom always honor user selection.
     * - Default Hindi replies in Hindi for Hindi/empty input, switches naturally to English
     *   for clearly English questions (e.g. "Explain how an API works."), and handles Hinglish.
     * - Auto Detect mirrors the detected input language while remaining sticky across ambiguous follow-ups.
     */
    fun resolveReplyLanguage(
        preference: LanguagePreference,
        userInput: String,
        previousLanguage: LanguagePreference? = null,
    ): LanguagePreference {
        val trimmed = userInput.trim()
        return when (preference) {
            LanguagePreference.ENGLISH -> LanguagePreference.ENGLISH
            LanguagePreference.HINGLISH -> LanguagePreference.HINGLISH
            LanguagePreference.CUSTOM -> LanguagePreference.CUSTOM
            LanguagePreference.AUTO_DETECT -> {
                if (trimmed.length <= 8 && previousLanguage != null && previousLanguage != LanguagePreference.AUTO_DETECT) {
                    previousLanguage
                } else {
                    detectInputLanguage(trimmed)
                }
            }
            LanguagePreference.HINDI -> {
                if (trimmed.isEmpty()) LanguagePreference.HINDI
                else {
                    val detected = detectInputLanguage(trimmed)
                    when {
                        detected == LanguagePreference.ENGLISH && looksClearlyEnglishSentence(trimmed) -> LanguagePreference.ENGLISH
                        detected == LanguagePreference.HINGLISH -> LanguagePreference.HINGLISH
                        else -> LanguagePreference.HINDI
                    }
                }
            }
        }
    }

    private fun looksClearlyEnglishSentence(text: String): Boolean {
        val lower = text.lowercase(Locale.ROOT)
        val hasDevanagari = text.any { it.code in 0x0900..0x097F }
        if (hasDevanagari) return false
        val words = lower.split(Regex("""[^a-z0-9]+""")).filter { it.isNotEmpty() }
        if (words.size < 2) return false
        val hinglishHits = words.count { it in HINGLISH_MARKERS }
        return hinglishHits == 0
    }

    /** Builds the system-prompt language directive preserving technical terms intact. */
    fun buildSystemInstruction(
        preference: LanguagePreference,
        userInput: String = "",
        previousLanguage: LanguagePreference? = null,
        customNote: String = "",
    ): String {
        val resolved = resolveReplyLanguage(preference, userInput, previousLanguage)
        val techRule = "Keep standard technical terms unchanged in English letters ($TECH_TERMS)."
        return when (resolved) {
            LanguagePreference.HINDI ->
                "Reply in natural, concise Indian Hindi using Devanagari script. $techRule " +
                    "Understand everyday Indian expressions and mixed Hindi-English queries seamlessly."
            LanguagePreference.HINGLISH ->
                "Reply in natural, concise Hinglish (conversational Indian Hindi in Latin letters). $techRule"
            LanguagePreference.ENGLISH ->
                "Reply in natural, clear, concise English."
            LanguagePreference.CUSTOM -> {
                val extra = customNote.trim().ifBlank { "natural Indian Hindi in Devanagari" }
                "Language preference: $extra. $techRule"
            }
            LanguagePreference.AUTO_DETECT ->
                "Match the user's language naturally (Hindi in Devanagari, Hinglish, or English). $techRule"
        }
    }
}
