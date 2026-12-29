package com.jarvis.assistant.persona

import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Jarvis's voice: how it greets and what short acknowledgements it uses, in English or Hindi. Pure logic. */
object Persona {
    enum class Daypart(val word: String, val hindiWord: String) {
        MORNING("morning", "सुप्रभात"),
        AFTERNOON("afternoon", "नमस्कार"),
        EVENING("evening", "शुभ संध्या"),
    }

    fun daypart(hour: Int): Daypart = when (hour) {
        in 4..11 -> Daypart.MORNING
        in 12..16 -> Daypart.AFTERNOON
        else -> Daypart.EVENING
    }

    /** First wake of the day, when nothing has been asked yet. */
    fun greeting(hour: Int, speechLanguage: String = "en"): String =
        if (ReplyLanguage.isHindi(speechLanguage)) {
            "नमस्ते सर, ${daypart(hour).hindiWord}। आज मैं आपकी क्या सहायता करूँ?"
        } else {
            "Hello sir, good ${daypart(hour).word}. What's the task for today?"
        }

    /** First wake of the day, when a command came with it: the greeting is folded into the reply. */
    fun greetingPrefix(hour: Int, speechLanguage: String = "en"): String =
        if (ReplyLanguage.isHindi(speechLanguage)) {
            "${daypart(hour).hindiWord}, सर।"
        } else {
            "Good ${daypart(hour).word}, sir."
        }

    /** All three English greetings, so the voice can pre-render them and speak them with no delay. */
    val ALL_GREETINGS: List<String> = Daypart.entries.map { "Hello sir, good ${it.word}. What's the task for today?" }

    /** All three Hindi greetings, for pre-rendering with a Hindi voice. */
    val ALL_HINDI_GREETINGS: List<String> = Daypart.entries.map {
        "नमस्ते सर, ${it.hindiWord}। आज मैं आपकी क्या सहायता करूँ?"
    }

    /** Short acknowledgements for slow requests. Never used for instant commands. */
    val ACKNOWLEDGEMENTS = listOf("One moment.", "Let me check.", "Working on it.", "Give me a second.")

    /** Hindi acknowledgements (Devanagari, so a Hindi voice reads them naturally). */
    val ACKNOWLEDGEMENTS_HINDI = listOf("एक पल।", "देखता हूँ।", "काम चल रहा है।", "ज़रा रुकिए।")

    /** Picks an acknowledgement in the current reply language, never the same one twice in a row. */
    class AckPicker(
        private val random: java.util.Random = java.util.Random(),
        private val speechLanguage: () -> String = { "en" },
    ) {
        private var last = -1
        private var lastLanguage = ""

        fun next(): String {
            val language = if (ReplyLanguage.isHindi(speechLanguage())) "hi" else "en"
            val choices = if (language == "hi") ACKNOWLEDGEMENTS_HINDI else ACKNOWLEDGEMENTS
            if (language != lastLanguage) { last = -1; lastLanguage = language }
            var i = random.nextInt(choices.size)
            if (i == last) i = (i + 1) % choices.size
            last = i
            return choices[i]
        }
    }
}

interface GreetingStore {
    /** The local date (yyyy-MM-dd) of the last greeting, or null if never. Must survive app restarts. */
    var lastDate: String?
}

/**
 * Greets once per local calendar day, in the language chosen in Settings ("en" or "hi"). The date is stored as text,
 * so a change of time zone or clock simply means a different date: a new day gets a greeting, the same date never
 * gets two.
 */
class DailyGreeting(
    private val store: GreetingStore,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    private val now: () -> Instant = { Instant.now() },
    private val speechLanguage: () -> String = { "en" },
) {
    fun today(): String = LocalDate.now(Clock.fixed(now(), zone())).toString()

    fun hour(): Int = now().atZone(zone()).hour

    fun isDue(): Boolean = store.lastDate != today()

    fun markGreeted() {
        store.lastDate = today()
    }

    /** The greeting to speak now, or null when today's greeting was already given. Marks it as given. */
    fun takeGreeting(): String? =
        if (isDue()) Persona.greeting(hour(), speechLanguage()).also { markGreeted() } else null

    /** Same, for a reply that already carries the user's command. */
    fun takePrefix(): String? =
        if (isDue()) Persona.greetingPrefix(hour(), speechLanguage()).also { markGreeted() } else null
}
