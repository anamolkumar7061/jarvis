package com.jarvis.assistant.persona

import java.util.Locale

/**
 * The language Jarvis answers in. Hindi mode is the primary, Hindi-first experience: the user may speak Hindi,
 * Hinglish or English, and replies are in Hindi (Devanagari) so a Hindi voice such as Piper can read them aloud.
 * English mode listens and replies in English. Models are told so explicitly, because a request, a remembered note
 * or the screen containing another language otherwise makes them switch.
 */
object ReplyLanguage {

    /** One line for the model, given with every request. [speechLanguage] is "en" or "hi" (see Settings). */
    fun instruction(speechLanguage: String): String =
        if (isHindi(speechLanguage)) {
            "The user may speak Hindi, Hinglish or English. Understand all of them and always reply in Hindi, " +
                "written in Devanagari script, in short natural sentences that a Hindi voice can read aloud. " +
                "Keep app names, contact names and file names unchanged when needed. Never reply in Latin-script " +
                "Hinglish or in English."
        } else {
            "Always answer in English, even when the request, the screen or earlier messages contain Hindi or another language."
        }

    fun isHindi(speechLanguage: String): Boolean = speechLanguage == "hi"

    /** What Jarvis says when woken and the user has not started speaking yet: the greeting, otherwise this. */
    fun yes(speechLanguage: String): String = if (isHindi(speechLanguage)) "हाँ?" else "Yes?"

    /**
     * The language Google's recognizer listens for. English is asked for by name: left unset, the recognizer uses the
     * phone's language, so a phone set to Hindi heard English commands as Hindi.
     */
    fun recognizerTag(speechLanguage: String, phone: Locale = Locale.getDefault()): String = when {
        isHindi(speechLanguage) -> "hi-IN"
        else -> englishTag(phone)
    }

    /** English for the phone's region where that is a common variant (India, UK...), otherwise US English. */
    fun englishTag(phone: Locale = Locale.getDefault()): String = when {
        phone.language == "en" && phone.country.isNotEmpty() -> "en-${phone.country}"
        phone.country == "IN" -> "en-IN"
        else -> "en-US"
    }

    /** Locale used by Android's built-in voice: Hindi in Hindi mode, the phone's English otherwise. */
    fun voiceTag(speechLanguage: String): String =
        if (isHindi(speechLanguage)) "hi-IN" else englishTag()
}
