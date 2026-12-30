package com.anamol.jarvis.persona

import com.anamol.jarvis.Settings

/**
 * User-configurable personality layer applied consistently across every AI provider.
 * Supports natural English, Hindi, and Hinglish responses with selectable tone and custom instructions.
 */
data class PersonalityConfig(
    val assistantName: String = DEFAULT_NAME,
    val responseLanguage: String = LANG_AUTO, // "auto", "en", "hi", "hinglish"
    val responseStyle: String = STYLE_BALANCED, // "concise", "balanced", "detailed", "friendly"
    val customGreeting: String = "",
    val instructions: String = "",
) {
    fun buildPromptBlock(): String = buildString {
        val safeName = assistantName.trim().ifBlank { DEFAULT_NAME }
        append("Identity: You are $safeName, an intelligent Android AI assistant.\n")
        when (responseLanguage) {
            LANG_EN -> append("Language: Always reply in natural, clear English.\n")
            LANG_HI -> append("Language: Reply in natural Hindi (Devanagari script or simple conversational Hindi).\n")
            LANG_HINGLISH -> append("Language: Reply in natural Hinglish (conversational Hindi written in English letters, matching how the user speaks).\n")
            else -> append("Language: Match the user's language naturally (English, Hindi, or Hinglish).\n")
        }
        when (responseStyle) {
            STYLE_CONCISE -> append("Style: Be concise and direct. Keep answers short unless the user asks for details.\n")
            STYLE_DETAILED -> append("Style: Explain clearly step by step with practical context when solving complex tasks.\n")
            STYLE_FRIENDLY -> append("Style: Be warm, helpful, and natural while staying focused on the task.\n")
            else -> append("Style: Be natural and concise for simple questions; explain complicated tasks step by step.\n")
        }
        val extra = instructions.trim().take(600)
        if (extra.isNotEmpty()) append("Custom instructions: $extra\n")
    }

    fun greetingForHour(hour: Int): String {
        val custom = customGreeting.trim()
        if (custom.isNotEmpty()) return custom
        val daypart = Persona.daypart(hour).word
        val safeName = assistantName.trim().ifBlank { DEFAULT_NAME }
        return when (responseLanguage) {
            LANG_HI -> "नमस्ते, शुभ ${when (daypart) { "morning" -> "प्रभात"; "afternoon" -> "दोपहर"; else -> "संध्या" }}। मैं $safeName हूँ, आज क्या मदद करूँ?"
            LANG_HINGLISH -> "Hello! Good $daypart. Main $safeName hoon — aaj kya kaam karna hai?"
            else -> "Good $daypart. I'm $safeName. How can I help today?"
        }
    }

    companion object {
        const val DEFAULT_NAME = "Jarvis"
        const val LANG_AUTO = "auto"
        const val LANG_EN = "en"
        const val LANG_HI = "hi"
        const val LANG_HINGLISH = "hinglish"

        const val STYLE_CONCISE = "concise"
        const val STYLE_BALANCED = "balanced"
        const val STYLE_DETAILED = "detailed"
        const val STYLE_FRIENDLY = "friendly"

        fun fromSettings(settings: Settings): PersonalityConfig = PersonalityConfig(
            assistantName = settings.assistantName,
            responseLanguage = settings.responseLanguage,
            responseStyle = settings.responseStyle,
            customGreeting = settings.customGreeting,
            instructions = settings.personalityInstructions,
        )
    }
}
