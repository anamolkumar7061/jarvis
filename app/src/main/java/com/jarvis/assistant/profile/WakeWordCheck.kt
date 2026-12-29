package com.jarvis.assistant.profile

import java.util.Locale

/** Result of checking whether a profile's wake word can be encoded for the pinned keyword spotter. */
data class WakeWordResult(
    val ok: Boolean,
    /** SentencePiece pieces used by the KWS model, or an empty list when unsupported. */
    val pieces: List<String> = emptyList(),
    val reason: String? = null,
)

/**
 * Validates a custom wake phrase against the GigaSpeech keyword model's unigram pieces.
 * Pure logic: pass the pieces loaded from assets/wake-pieces.txt on Android, or a small map in tests.
 */
object WakeWordCheck {
    private val valid = Regex("[A-Za-z]+(?: [A-Za-z]+)*")

    fun normalize(text: String): String = text.trim().replace(Regex("\\s+"), " ")

    fun tokenize(word: String, pieces: Map<String, Float>): List<String>? {
        val input = "▁${word.uppercase(Locale.ROOT)}"
        val n = input.length
        val best = FloatArray(n + 1) { Float.NEGATIVE_INFINITY }
        val previous = IntArray(n + 1)
        best[0] = 0f
        for (end in 1..n) {
            for (start in 0 until end) {
                val score = pieces[input.substring(start, end)] ?: continue
                if (best[start] + score > best[end]) {
                    best[end] = best[start] + score
                    previous[end] = start
                }
            }
        }
        if (!best[n].isFinite()) return null
        val out = mutableListOf<String>()
        var end = n
        while (end > 0) {
            val start = previous[end]
            out += input.substring(start, end)
            end = start
        }
        return out.asReversed()
    }

    fun check(phrase: String, pieces: Map<String, Float>): WakeWordResult {
        val normalized = normalize(phrase)
        if (normalized.isEmpty() || normalized.length > 40 || !valid.matches(normalized)) {
            return WakeWordResult(false, reason = "Use 1–40 English letters and spaces (e.g. \"Hey Ultron\").")
        }
        val tokens = mutableListOf<String>()
        for (word in normalized.split(' ')) {
            val piece = tokenize(word, pieces) ?: return WakeWordResult(
                false, reason = "The offline wake-word model does not know \"$word\". Try a different English phrase.",
            )
            tokens += piece
        }
        return WakeWordResult(true, tokens)
    }

    /** Keyword line written to jarvis_keywords.txt for sherpa-onnx's KeywordSpotter. */
    fun keywordLine(phrase: String, pieces: Map<String, Float>, tag: String = "CUSTOM"): String? {
        val result = check(phrase, pieces)
        if (!result.ok) return null
        return "${result.pieces.joinToString(" ")} :2.0 #0.1 @$tag"
    }
}
