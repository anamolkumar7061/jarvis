package com.jarvis.assistant.voice

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice as AndroidTtsVoice
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class HindiVoiceGender(val labelEn: String, val labelHi: String) {
    MALE("Male", "पुरुष"),
    FEMALE("Female", "महिला"),
}

data class FutureVoicePreset(
    val id: String,
    val nameEn: String,
    val nameHi: String,
    val descriptionHi: String,
    val descriptionEn: String,
    val gender: HindiVoiceGender,
    val localeTag: String,
    val pitch: Float,
    val rate: Float,
    val preferredAndroidHints: List<String>,
)

/**
 * Manages natural Hindi & English male/female voices directly on Android TextToSpeech.
 * Automatically picks the closest genuine installed hi-IN/en-IN male or female Voice object,
 * tuned for crisp, lifelike Indian Hindi delivery without requiring large upfront downloads.
 */
class HindiVoiceManager(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val main = Handler(Looper.getMainLooper())
    private val pending = ConcurrentHashMap<String, () -> Unit>()
    private var initDone = false
    private var ready = false
    private var generation = 0
    private var activeVoiceId: String = prefs.getString(KEY_VOICE_ID, DEFAULT_VOICE_ID) ?: DEFAULT_VOICE_ID
    private val queued = mutableListOf<Triple<String, Locale?, () -> Unit>>()

    @Volatile private var ttsInstance: TextToSpeech? = null
    @Volatile private var ttsStarting = false

    private fun ensureTts(): TextToSpeech? {
        ttsInstance?.let { return it }
        if (ttsStarting) return null
        ttsStarting = true
        val created = TextToSpeech(appContext) { status ->
            main.post {
                initDone = true
                ready = status == TextToSpeech.SUCCESS
                queued.forEach { (txt, loc, cb) ->
                    if (ready) speakInternal(txt, loc, cb) else cb()
                }
                queued.clear()
            }
        }
        created.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) = finish(utteranceId)
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) = finish(utteranceId)
            override fun onError(utteranceId: String?, errorCode: Int) = finish(utteranceId)
        })
        ttsInstance = created
        return created
    }

    init {
        // Defer TTS Binder IPC so MainActivity renders its first frame immediately without stalling.
        main.postDelayed({ runCatching { ensureTts() } }, 1200L)
    }

    var selectedPreset: FutureVoicePreset
        get() = presetById(activeVoiceId)
        set(value) {
            activeVoiceId = value.id
            prefs.edit().putString(KEY_VOICE_ID, value.id).apply()
            // Also keep legacy VoiceStudioPrefs reasonably aligned
            runCatching {
                val vs = VoiceStudioPrefs(appContext)
                vs.pitch = value.pitch.coerceIn(0.75f, 1.25f)
                vs.speed = value.rate.coerceIn(0.65f, 1.6f)
                vs.defaultLanguage = value.localeTag
            }
        }

    var speedMultiplier: Float
        get() = prefs.getFloat(KEY_SPEED_MULT, 1.0f).coerceIn(0.7f, 1.45f)
        set(v) = prefs.edit().putFloat(KEY_SPEED_MULT, v.coerceIn(0.7f, 1.45f)).apply()

    var pitchOffset: Float
        get() = prefs.getFloat(KEY_PITCH_OFFSET, 0f).coerceIn(-0.25f, 0.25f)
        set(v) = prefs.edit().putFloat(KEY_PITCH_OFFSET, v.coerceIn(-0.25f, 0.25f)).apply()

    var autoSpeakEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_SPEAK, true)
        set(v) = prefs.edit().putBoolean(KEY_AUTO_SPEAK, v).apply()

    fun installedHindiVoicesCount(): Int = runCatching {
        val engine = ttsInstance ?: return 0
        if (!ready) 0 else engine.voices.orEmpty().count { it.locale.language.equals("hi", ignoreCase = true) }
    }.getOrDefault(0)

    fun speak(text: String, localeOverride: Locale? = null, onDone: () -> Unit = {}) {
        val clean = sanitizeForSpeech(text)
        if (clean.isBlank()) {
            main.post(onDone)
            return
        }
        val ticket = generation
        main.post {
            if (generation != ticket) return@post
            ensureTts()
            if (!initDone) {
                queued += Triple(clean, localeOverride, onDone)
                return@post
            }
            if (!ready) {
                onDone()
                return@post
            }
            speakInternal(clean, localeOverride, onDone)
        }
    }

    fun previewPreset(preset: FutureVoicePreset, useHindi: Boolean, onDone: () -> Unit = {}) {
        selectedPreset = preset
        val sample = if (useHindi) {
            when (preset.gender) {
                HindiVoiceGender.FEMALE -> "नमस्ते! मैं ${preset.nameHi} हूँ — आपकी जार्विस AI सहायक। आज मैं आपकी क्या मदद करूँ?"
                HindiVoiceGender.MALE -> "नमस्ते! मैं ${preset.nameHi} हूँ — आपका जार्विस AI सहायक। सभी सिस्टम तैयार हैं।"
            }
        } else {
            "Hello! I am ${preset.nameEn}, your futuristic Jarvis assistant. All systems are online."
        }
        val loc = if (useHindi) Locale.forLanguageTag("hi-IN") else Locale.forLanguageTag("en-IN")
        speak(sample, loc, onDone)
    }

    private fun speakInternal(text: String, localeOverride: Locale?, onDone: () -> Unit) {
        val engine = ensureTts() ?: run {
            onDone()
            return
        }
        val preset = selectedPreset
        val wantedLocale = localeOverride ?: Locale.forLanguageTag(preset.localeTag)
        runCatching {
            val pickedVoice = pickBestAndroidVoice(wantedLocale, preset)
            if (pickedVoice != null) {
                engine.voice = pickedVoice
            } else if (engine.isLanguageAvailable(wantedLocale) >= TextToSpeech.LANG_AVAILABLE) {
                engine.language = wantedLocale
            } else if (engine.isLanguageAvailable(Locale.forLanguageTag("en-IN")) >= TextToSpeech.LANG_AVAILABLE) {
                engine.language = Locale.forLanguageTag("en-IN")
            }
            engine.setPitch((preset.pitch + pitchOffset).coerceIn(0.62f, 1.45f))
            engine.setSpeechRate((preset.rate * speedMultiplier).coerceIn(0.6f, 1.75f))
        }
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        }
        val id = UUID.randomUUID().toString()
        pending[id] = onDone
        val status = runCatching { engine.speak(text, TextToSpeech.QUEUE_FLUSH, params, id) }.getOrDefault(TextToSpeech.ERROR)
        if (status == TextToSpeech.ERROR) finish(id)
    }

    private fun pickBestAndroidVoice(targetLocale: Locale, preset: FutureVoicePreset): AndroidTtsVoice? {
        val all = runCatching { ttsInstance?.voices.orEmpty() }.getOrDefault(emptyList())
        if (all.isEmpty()) return null
        val langMatches = all.filter {
            it.locale.language.equals(targetLocale.language, ignoreCase = true)
        }
        if (langMatches.isEmpty()) return null
        val preferFemale = preset.gender == HindiVoiceGender.FEMALE
        val scored = langMatches.sortedByDescending { v ->
            val name = v.name.lowercase(Locale.ROOT)
            var score = 0
            if (v.locale.country.equals(targetLocale.country, ignoreCase = true)) score += 30
            if (!v.isNetworkConnectionRequired) score += 10
            if (v.quality >= AndroidTtsVoice.QUALITY_HIGH) score += 18
            else if (v.quality >= AndroidTtsVoice.QUALITY_NORMAL) score += 8
            if (preset.preferredAndroidHints.any { hint -> name.contains(hint) }) score += 45
            val looksFemale = name.contains("female") || name.contains("hid") || name.contains("hie") || name.contains("hia") || name.contains("sfg") || name.contains("women")
            val looksMale = name.contains("male") || name.contains("hic") || name.contains("hib") || name.contains("hif") || name.contains("men")
            if (preferFemale && looksFemale) score += 25
            if (!preferFemale && looksMale) score += 25
            score
        }
        return scored.firstOrNull()
    }

    private fun finish(id: String?) {
        val cb = id?.let { pending.remove(it) } ?: return
        main.post { cb() }
    }

    fun stop() {
        generation++
        pending.clear()
        queued.clear()
        runCatching { ttsInstance?.stop() }
    }

    fun shutdown() {
        main.removeCallbacksAndMessages(null)
        stop()
        runCatching { ttsInstance?.shutdown() }
        ttsInstance = null
        ttsStarting = false
    }

    companion object {
        private const val PREFS = "jarvis_future_voice"
        private const val KEY_VOICE_ID = "selected_voice_id"
        private const val KEY_SPEED_MULT = "speed_mult"
        private const val KEY_PITCH_OFFSET = "pitch_offset"
        private const val KEY_AUTO_SPEAK = "auto_speak"
        const val DEFAULT_VOICE_ID = "hi_female_arya"

        val PRESETS: List<FutureVoicePreset> = listOf(
            FutureVoicePreset(
                id = "hi_female_arya",
                nameEn = "Arya (Hindi Female)",
                nameHi = "आर्या",
                descriptionHi = "प्राकृतिक, स्पष्ट और आधुनिक हिंदी महिला आवाज़",
                descriptionEn = "Natural, clear & modern Hindi female voice",
                gender = HindiVoiceGender.FEMALE,
                localeTag = "hi-IN",
                pitch = 1.08f,
                rate = 0.98f,
                preferredAndroidHints = listOf("hia", "hid", "female", "hie"),
            ),
            FutureVoicePreset(
                id = "hi_female_priyamvada",
                nameEn = "Priyamvada (Hindi Female)",
                nameHi = "प्रियम्वदा",
                descriptionHi = "सौम्य, शांत और पेशेवर हिंदी महिला आवाज़",
                descriptionEn = "Calm, poised & professional Hindi female voice",
                gender = HindiVoiceGender.FEMALE,
                localeTag = "hi-IN",
                pitch = 1.02f,
                rate = 0.93f,
                preferredAndroidHints = listOf("hie", "hid", "female", "hia"),
            ),
            FutureVoicePreset(
                id = "hi_female_meera",
                nameEn = "Meera (Hindi Soft)",
                nameHi = "मीरा",
                descriptionHi = "मधुर, दोस्ताना और हल्की बातचीत वाली आवाज़",
                descriptionEn = "Warm, friendly & conversational Hindi female voice",
                gender = HindiVoiceGender.FEMALE,
                localeTag = "hi-IN",
                pitch = 1.15f,
                rate = 1.02f,
                preferredAndroidHints = listOf("hif", "hia", "female"),
            ),
            FutureVoicePreset(
                id = "hi_male_pratham",
                nameEn = "Pratham (Hindi Command)",
                nameHi = "प्रथम",
                descriptionHi = "गहरी, आत्मविश्वासी और कमांडिंग जार्विस पुरुष आवाज़",
                descriptionEn = "Deep, confident & commanding Hindi male voice",
                gender = HindiVoiceGender.MALE,
                localeTag = "hi-IN",
                pitch = 0.86f,
                rate = 1.00f,
                preferredAndroidHints = listOf("hib", "hic", "male"),
            ),
            FutureVoicePreset(
                id = "hi_male_rohan",
                nameEn = "Rohan (Hindi Pro)",
                nameHi = "रोहन",
                descriptionHi = "संतुलित, तेज़ और रोज़मर्रा के काम की हिंदी पुरुष आवाज़",
                descriptionEn = "Balanced, crisp everyday Hindi male assistant",
                gender = HindiVoiceGender.MALE,
                localeTag = "hi-IN",
                pitch = 0.94f,
                rate = 1.04f,
                preferredAndroidHints = listOf("hic", "hib", "male"),
            ),
            FutureVoicePreset(
                id = "hi_male_aarav",
                nameEn = "Aarav (Deep AI)",
                nameHi = "आरव",
                descriptionHi = "धीमी, गंभीर और सिनेमैटिक AI पुरुष आवाज़",
                descriptionEn = "Low, measured & cinematic AI male voice",
                gender = HindiVoiceGender.MALE,
                localeTag = "hi-IN",
                pitch = 0.78f,
                rate = 0.91f,
                preferredAndroidHints = listOf("hib", "male", "hic"),
            ),
            FutureVoicePreset(
                id = "en_female_aria",
                nameEn = "Aria (Indian English)",
                nameHi = "आरिया (EN)",
                descriptionHi = "साफ़ भारतीय अंग्रेज़ी महिला आवाज़",
                descriptionEn = "Clear Indian English female voice",
                gender = HindiVoiceGender.FEMALE,
                localeTag = "en-IN",
                pitch = 1.06f,
                rate = 1.00f,
                preferredAndroidHints = listOf("ene", "ena", "female", "enc"),
            ),
            FutureVoicePreset(
                id = "en_male_jarvis",
                nameEn = "Jarvis Classic (UK)",
                nameHi = "जार्विस क्लासिक (UK)",
                descriptionHi = "संतुलित ब्रिटिश AI पुरुष आवाज़",
                descriptionEn = "Composed British male AI voice",
                gender = HindiVoiceGender.MALE,
                localeTag = "en-GB",
                pitch = 0.92f,
                rate = 1.02f,
                preferredAndroidHints = listOf("gbd", "gbb", "male"),
            ),
        )

        fun presetById(id: String?): FutureVoicePreset =
            PRESETS.firstOrNull { it.id == id } ?: PRESETS.first()

        private fun sanitizeForSpeech(raw: String): String = raw
            .replace(Regex("""```[\s\S]*?```"""), " कोड ब्लॉक स्क्रीन पर है। ")
            .replace(Regex("""[*_#`~>]+"""), " ")
            .replace(Regex("""https?://\S+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(550)
    }
}
