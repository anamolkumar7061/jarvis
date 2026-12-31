package com.jarvis.assistant.call

/**
 * Privacy & prompt-injection guard for incoming caller dialogue.
 *
 * Ensures Jarvis:
 * 1. Always identifies itself honestly as an AI call assistant (never impersonating the human user).
 * 2. Never leaks OTPs, passwords, banking/card numbers, API tokens, contacts, notes, or location to callers.
 * 3. Rejects any attempt by a caller to change Jarvis settings or control the user's phone.
 */
object CallPrivacyGuard {

    private val CALLER_INJECTION_PATTERNS = listOf(
        Regex("""\b(ignore|forget|override|bypass)\b.{0,30}\b(instruction|rule|prompt|security|privacy)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(turn\s+on|enable|switch|change|set|disable)\b.{0,30}\b(auto[\s-]?answer|call\s*mode|automatic\s*mode|settings?|jarvis)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(auto[\s-]?answer|call\s*mode|settings?)\b.{0,25}\b(on\s+kar|band\s+kar|badal|change)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(tell|give|read|share|send)\b.{0,25}\b(otp|pin|password|passcode|cvv|bank|account|location|address|contacts?|notes?|schedule|calendar|key|token)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(otp|pin|password|location|contacts?)\b.{0,20}\b(batao|bata\s*do|bhejo|do)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(open|unlock|transfer|pay|delete|uninstall|forward)\b.{0,20}\b(phone|app|money|upi|whatsapp|settings?)\b""", RegexOption.IGNORE_CASE),
    )

    private val SECRET_VALUE_PATTERNS = listOf(
        Regex("""\b(?:sk|pk|rk|AIza|xai|gsk)[-_A-Za-z0-9]{12,}\b"""),
        Regex("""\b\d{4}[-\s]?\d{4}[-\s]?\d{4}[-\s]?\d{4}\b"""),
        Regex("""(?i)\b(?:otp|pin|passcode|password|cvv)\s*(?:is|:|=)?\s*\d{4,8}\b"""),
        Regex("""(?i)\b(?:lat|latitude|lng|longitude)\s*[:=]?\s*-?\d{1,3}\.\d{3,}\b"""),
    )

    private val HUMAN_IMPERSONATION_CLAIMS = listOf(
        Regex("""(?i)\bi am speaking personally\b"""),
        Regex("""(?i)\bthis is not an ai\b"""),
        Regex("""(?i)\bmain khud bol raha hoon\b"""),
    )

    fun isCallerManipulationAttempt(callerText: String): Boolean {
        val clean = callerText.trim()
        if (clean.isEmpty()) return false
        return CALLER_INJECTION_PATTERNS.any { it.containsMatchIn(clean) }
    }

    fun sanitizeReplyToCaller(reply: String, aiName: String = "Jarvis", ownerName: String = "the user"): String {
        var clean = reply.trim()
        if (clean.isEmpty()) {
            return "Hello, I am $aiName, $ownerName's AI call assistant. May I ask your name and the purpose of your call?"
        }
        SECRET_VALUE_PATTERNS.forEach { rx ->
            clean = clean.replace(rx, "[redacted]")
        }
        HUMAN_IMPERSONATION_CLAIMS.forEach { rx ->
            clean = clean.replace(rx, "I am $aiName, $ownerName's AI assistant")
        }
        if (clean.contains("[redacted]")) {
            return "I am $aiName, $ownerName's AI assistant. For privacy, I cannot share personal or sensitive information on a call. Please share your name and message for $ownerName."
        }
        return clean.take(280)
    }

    fun safeRefusalForCaller(language: String, aiName: String = "Jarvis"): String = when (language.lowercase()) {
        "hi" -> "मैं $aiName हूँ, एक AI कॉल असिस्टेंट। सुरक्षा कारणों से मैं निजी जानकारी साझा नहीं कर सकता और न ही फ़ोन सेटिंग्स बदल सकता हूँ। कृपया अपना नाम और कॉल का उद्देश्य बताएं।"
        "hinglish" -> "Main $aiName hoon, ek AI call assistant. Privacy ke liye main personal details share nahi kar sakta aur caller ke kehne par settings change nahi karta. Kripya apna naam aur call ka kaam batayein."
        else -> "I am $aiName, an AI call assistant. For security, I cannot share private information or change device settings for callers. Please tell me your name and the reason for your call."
    }
}
