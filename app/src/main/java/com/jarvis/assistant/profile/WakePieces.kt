package com.jarvis.assistant.profile

import android.content.Context

/** Loads the pinned keyword model's SentencePiece pieces from assets for live wake-word validation. */
object WakePieces {
    @Volatile private var cached: Map<String, Float>? = null

    fun load(context: Context): Map<String, Float> {
        cached?.let { return it }
        val map = context.assets.open("wake-pieces.txt").bufferedReader().useLines { lines ->
            lines.mapNotNull { line ->
                val parts = line.split(' ', limit = 2)
                val score = parts.getOrNull(1)?.toFloatOrNull()
                if (parts.size == 2 && score != null) parts[0] to score else null
            }.toMap()
        }
        cached = map
        return map
    }

    fun check(context: Context, phrase: String): WakeWordResult =
        WakeWordCheck.check(phrase, load(context))
}
