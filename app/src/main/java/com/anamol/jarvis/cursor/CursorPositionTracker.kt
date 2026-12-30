package com.anamol.jarvis.cursor

import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Component #4 — Cursor Position Tracker.
 * Tracks viewport bounds, current pointer coordinates, and resolves word/sentence/paragraph
 * bounding boxes. Uses real API 26+ Accessibility character locations when supported by the
 * target app, and falls back honestly (`isExact = false`) to proportional multi-line estimation.
 */
class CursorPositionTracker {

    @Volatile
    var viewportWidth: Int = 720
        private set

    @Volatile
    var viewportHeight: Int = 1280
        private set

    @Volatile
    var primaryX: Float = 360f
        private set

    @Volatile
    var primaryY: Float = 576f
        private set

    @Volatile
    var activeWordBounds: CursorWordBounds? = null
        private set

    fun updateViewport(width: Int, height: Int) {
        if (width > 0) viewportWidth = width
        if (height > 0) viewportHeight = height
    }

    fun updatePrimaryPosition(x: Float, y: Float) {
        primaryX = x
        primaryY = y
    }

    fun setActiveWordBounds(bounds: CursorWordBounds?) {
        activeWordBounds = bounds
    }

    /**
     * Resolves exact character/word bounds using [AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY]
     * on API 26+ when the app provides them; otherwise falls back to proportional multi-line estimation
     * explicitly flagged with `isExact = false`.
     */
    fun resolveWordBounds(node: AccessibilityNodeInfo): List<CursorWordBounds> {
        val text = (node.text ?: node.contentDescription)?.toString().orEmpty()
        if (text.isBlank()) return emptyList()
        val rect = Rect().also { node.getBoundsInScreen(it) }
        val spans = extractWordSpans(text)
        if (spans.isEmpty()) return emptyList()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && rect.width() > 0 && rect.height() > 0) {
            val extra = Bundle().apply {
                putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_START_INDEX, 0)
                putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_LENGTH, text.length.coerceAtMost(512))
            }
            val ok = runCatching {
                node.refreshWithExtraData(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY, extra)
            }.getOrDefault(false)
            if (ok) {
                @Suppress("DEPRECATION")
                val rects = extra.getParcelableArray(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY)
                if (rects != null && rects.isNotEmpty()) {
                    val exact = spans.mapNotNull { (start, end) ->
                        var l = Float.MAX_VALUE
                        var t = Float.MAX_VALUE
                        var r = -Float.MAX_VALUE
                        var b = -Float.MAX_VALUE
                        var found = false
                        for (idx in start until end.coerceAtMost(rects.size)) {
                            val rf = rects[idx] as? RectF ?: continue
                            if (rf.width() <= 0f && rf.height() <= 0f) continue
                            found = true
                            if (rf.left < l) l = rf.left
                            if (rf.top < t) t = rf.top
                            if (rf.right > r) r = rf.right
                            if (rf.bottom > b) b = rf.bottom
                        }
                        if (!found) null
                        else CursorWordBounds(
                            word = text.substring(start, end),
                            startIndex = start,
                            endIndex = end,
                            left = l,
                            top = t,
                            right = r,
                            bottom = b,
                            isExact = true,
                        )
                    }
                    if (exact.isNotEmpty()) return exact
                }
            }
        }

        // Honest multi-line proportional fallback (explicitly marked isExact = false).
        return estimateWordBounds(
            text = text,
            left = rect.left.toFloat(),
            top = rect.top.toFloat(),
            right = rect.right.toFloat(),
            bottom = rect.bottom.toFloat(),
        )
    }

    companion object {
        private val WORD_REGEX = Regex("\\S+")
        private val SENTENCE_REGEX = Regex("[^.!?\\n]+[.!?]?")

        /** Extracts (startIndex, endIndex) spans for each word token. */
        fun extractWordSpans(text: String): List<Pair<Int, Int>> =
            WORD_REGEX.findAll(text).map { it.range.first to (it.range.last + 1) }.toList()

        /** Extracts (startIndex, endIndex) spans for sentences. */
        fun extractSentenceSpans(text: String): List<Pair<Int, Int>> =
            SENTENCE_REGEX.findAll(text)
                .map { it.range.first to (it.range.last + 1) }
                .filter { (s, e) -> text.substring(s, e).isNotBlank() }
                .toList()

        /** Extracts (startIndex, endIndex) spans for paragraphs separated by blank lines or newlines. */
        fun extractParagraphSpans(text: String): List<Pair<Int, Int>> {
            val out = mutableListOf<Pair<Int, Int>>()
            var start = 0
            text.split('\n').forEach { line ->
                val end = start + line.length
                if (line.isNotBlank()) out.add(start to end)
                start = end + 1
            }
            return out
        }

        /**
         * Pure-JVM multi-line word bounds estimator used when apps don't supply
         * Accessibility character rects. Always returns `isExact = false`.
         */
        fun estimateWordBounds(
            text: String,
            left: Float,
            top: Float,
            right: Float,
            bottom: Float,
            approxCharsPerLine: Int = 26,
            padX: Float = 12f,
            padY: Float = 8f,
        ): List<CursorWordBounds> {
            val spans = extractWordSpans(text)
            if (spans.isEmpty()) return emptyList()
            val innerW = (right - left - padX * 2f).coerceAtLeast(40f)
            val innerH = (bottom - top - padY * 2f).coerceAtLeast(24f)
            val maxChars = approxCharsPerLine.coerceAtLeast(8)

            // Greedily wrap words into visual lines.
            val lines = mutableListOf<MutableList<Pair<Int, Int>>>()
            var current = mutableListOf<Pair<Int, Int>>()
            var curLen = 0
            for (span in spans) {
                val wLen = (span.second - span.first).coerceAtLeast(1)
                if (current.isNotEmpty() && curLen + 1 + wLen > maxChars) {
                    lines.add(current)
                    current = mutableListOf()
                    curLen = 0
                }
                current.add(span)
                curLen += if (curLen == 0) wLen else wLen + 1
            }
            if (current.isNotEmpty()) lines.add(current)

            val lineH = (innerH / lines.size.coerceAtLeast(1)).coerceAtLeast(14f)
            val out = ArrayList<CursorWordBounds>(spans.size)

            lines.forEachIndexed { lineIdx, words ->
                val lineChars = words.sumOf { (it.second - it.first).coerceAtLeast(1) } + (words.size - 1).coerceAtLeast(0)
                val charW = (innerW / lineChars.coerceAtLeast(1)).coerceAtMost(innerW / 8f)
                var cursorX = left + padX
                val lineTop = top + padY + lineIdx * lineH
                val lineBot = (lineTop + lineH * 0.9f).coerceAtMost(bottom)
                words.forEach { (start, end) ->
                    val word = text.substring(start, end)
                    val wWidth = (word.length * charW).coerceAtLeast(charW)
                    out.add(
                        CursorWordBounds(
                            word = word,
                            startIndex = start,
                            endIndex = end,
                            left = cursorX,
                            top = lineTop,
                            right = (cursorX + wWidth).coerceAtMost(right),
                            bottom = lineBot,
                            isExact = false,
                        ),
                    )
                    cursorX += wWidth + charW
                }
            }
            return out
        }
    }
}
