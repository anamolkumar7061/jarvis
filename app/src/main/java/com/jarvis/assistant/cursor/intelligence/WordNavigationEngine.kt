package com.jarvis.assistant.cursor.intelligence

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import com.jarvis.assistant.cursor.CursorInteractionEngine
import com.jarvis.assistant.cursor.CursorPositionTracker
import com.jarvis.assistant.cursor.CursorWordBounds
import com.jarvis.assistant.cursor.TextNavMode

/**
 * Word-by-Word Text Intelligence Engine.
 * Supports character, word, sentence, and paragraph navigation, exact cursor placement,
 * word/range selection, select-all, copy, paste (editable guard), and multi-line wrapped layouts.
 * Explicitly reports `isExact = false` whenever proportional fallback bounds are used instead of
 * native API 26+ Accessibility character locations.
 */
class WordNavigationEngine(
    private val positionTracker: CursorPositionTracker = CursorPositionTracker(),
    private val interaction: CursorInteractionEngine = CursorInteractionEngine(),
) {
    @Volatile
    var lastMode: TextNavMode = TextNavMode.WORD
        private set

    @Volatile
    var lastIsExact: Boolean = false
        private set

    @Volatile
    var lastSummary: String = "Idle"
        private set

    /**
     * Resolves navigable spans for a live Accessibility text/label node.
     * Reuses [CursorPositionTracker.resolveWordBounds] for exact API 26+ char rects or honest fallback.
     */
    fun resolveSpans(node: AccessibilityNodeInfo, mode: TextNavMode = TextNavMode.WORD): List<CursorWordBounds> {
        val text = (node.text ?: node.contentDescription)?.toString().orEmpty()
        if (text.isBlank()) return emptyList()
        val rect = Rect().also { node.getBoundsInScreen(it) }
        val baseWords = positionTracker.resolveWordBounds(node)
        return aggregateSpans(
            text = text,
            wordBoxes = baseWords,
            boundsLeft = rect.left.toFloat(),
            boundsTop = rect.top.toFloat(),
            boundsRight = rect.right.toFloat(),
            boundsBottom = rect.bottom.toFloat(),
            mode = mode,
        )
    }

    /**
     * Pure-JVM navigable span computation used both on-device and in deterministic unit tests.
     * Handles CHARACTER, WORD, SENTENCE, and PARAGRAPH modes across multi-line wrapped text.
     */
    fun computeSpans(
        text: String,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        mode: TextNavMode = TextNavMode.WORD,
        approxCharsPerLine: Int = 26,
    ): List<CursorWordBounds> {
        if (text.isBlank()) return emptyList()
        val wordBoxes = CursorPositionTracker.estimateWordBounds(
            text = text,
            left = left,
            top = top,
            right = right,
            bottom = bottom,
            approxCharsPerLine = approxCharsPerLine,
        )
        return aggregateSpans(text, wordBoxes, left, top, right, bottom, mode)
    }

    fun stepWord(
        spans: List<CursorWordBounds>,
        currentIndex: Int,
        forward: Boolean = true,
        mode: TextNavMode = TextNavMode.WORD,
    ): TextNavigationResult {
        lastMode = mode
        if (spans.isEmpty()) {
            lastIsExact = false
            lastSummary = "No text tokens available"
            return TextNavigationResult(
                success = false,
                mode = mode,
                activeSpan = null,
                selectionStart = 0,
                selectionEnd = 0,
                totalTokens = 0,
                currentIndex = -1,
                isExact = false,
                message = lastSummary,
            )
        }
        val nextIdx = if (currentIndex < 0) {
            if (forward) 0 else spans.lastIndex
        } else {
            (currentIndex + if (forward) 1 else -1).coerceIn(0, spans.lastIndex)
        }
        val active = spans[nextIdx]
        positionTracker.setActiveWordBounds(active)
        positionTracker.updatePrimaryPosition(active.centerX, active.centerY)
        lastIsExact = active.isExact
        lastSummary = "${mode.label} [${nextIdx + 1}/${spans.size}] '${active.word.take(18)}' exact=${active.isExact}"
        return TextNavigationResult(
            success = true,
            mode = mode,
            activeSpan = active,
            selectionStart = active.startIndex,
            selectionEnd = active.endIndex,
            totalTokens = spans.size,
            currentIndex = nextIdx,
            isExact = active.isExact,
            message = lastSummary,
        )
    }

    fun placeCursorAtWord(
        node: AccessibilityNodeInfo?,
        spans: List<CursorWordBounds>,
        index: Int,
        selectSpan: Boolean = false,
    ): TextNavigationResult {
        if (spans.isEmpty() || index !in spans.indices) {
            return TextNavigationResult(false, lastMode, null, 0, 0, spans.size, -1, false, "Word index out of range")
        }
        val span = spans[index]
        val start = span.startIndex
        val end = if (selectSpan) span.endIndex else span.startIndex
        val ok = if (node != null && node.isEditable) interaction.setSelection(node, start, end) else node == null
        positionTracker.setActiveWordBounds(span)
        positionTracker.updatePrimaryPosition(span.centerX, span.centerY)
        lastIsExact = span.isExact
        lastSummary = "${if (selectSpan) "Selected" else "Placed cursor at"} '${span.word.take(18)}' ($start..$end) exact=${span.isExact}"
        return TextNavigationResult(
            success = ok,
            mode = lastMode,
            activeSpan = span,
            selectionStart = start,
            selectionEnd = end,
            totalTokens = spans.size,
            currentIndex = index,
            isExact = span.isExact,
            message = lastSummary,
        )
    }

    fun selectAll(node: AccessibilityNodeInfo?): Boolean = interaction.selectAll(node)

    fun copy(node: AccessibilityNodeInfo?): Boolean = interaction.copy(node)

    fun paste(node: AccessibilityNodeInfo?): Boolean {
        if (node == null || !node.isEditable) return false
        return interaction.paste(node)
    }

    private fun aggregateSpans(
        text: String,
        wordBoxes: List<CursorWordBounds>,
        boundsLeft: Float,
        boundsTop: Float,
        boundsRight: Float,
        boundsBottom: Float,
        mode: TextNavMode,
    ): List<CursorWordBounds> {
        if (wordBoxes.isEmpty()) return emptyList()
        return when (mode) {
            TextNavMode.WORD -> wordBoxes
            TextNavMode.DIRECT -> listOf(
                CursorWordBounds(
                    word = text.trim().take(48),
                    startIndex = 0,
                    endIndex = text.length,
                    left = boundsLeft,
                    top = boundsTop,
                    right = boundsRight,
                    bottom = boundsBottom,
                    isExact = wordBoxes.all { it.isExact },
                ),
            )
            TextNavMode.CHARACTER -> {
                val out = ArrayList<CursorWordBounds>(text.length)
                for (wb in wordBoxes) {
                    val len = (wb.endIndex - wb.startIndex).coerceAtLeast(1)
                    val charW = (wb.width / len).coerceAtLeast(1f)
                    for (offset in 0 until len) {
                        val idx = wb.startIndex + offset
                        val l = wb.left + offset * charW
                        val r = (l + charW).coerceAtMost(boundsRight)
                        out.add(
                            CursorWordBounds(
                                word = text.substring(idx, idx + 1),
                                startIndex = idx,
                                endIndex = idx + 1,
                                left = l,
                                top = wb.top,
                                right = r,
                                bottom = wb.bottom,
                                isExact = false,
                            ),
                        )
                    }
                }
                out
            }
            TextNavMode.SENTENCE -> spanGroups(
                text = text,
                ranges = CursorPositionTracker.extractSentenceSpans(text),
                wordBoxes = wordBoxes,
                boundsLeft = boundsLeft,
                boundsTop = boundsTop,
                boundsRight = boundsRight,
                boundsBottom = boundsBottom,
            )
            TextNavMode.PARAGRAPH -> spanGroups(
                text = text,
                ranges = CursorPositionTracker.extractParagraphSpans(text),
                wordBoxes = wordBoxes,
                boundsLeft = boundsLeft,
                boundsTop = boundsTop,
                boundsRight = boundsRight,
                boundsBottom = boundsBottom,
            )
        }
    }

    private fun spanGroups(
        text: String,
        ranges: List<Pair<Int, Int>>,
        wordBoxes: List<CursorWordBounds>,
        boundsLeft: Float,
        boundsTop: Float,
        boundsRight: Float,
        boundsBottom: Float,
    ): List<CursorWordBounds> {
        return ranges.mapNotNull { (start, end) ->
            val covered = wordBoxes.filter { it.endIndex > start && it.startIndex < end }
            val snippet = text.substring(start, end).trim()
            if (snippet.isEmpty()) return@mapNotNull null
            if (covered.isEmpty()) {
                CursorWordBounds(snippet, start, end, boundsLeft, boundsTop, boundsRight, boundsBottom, isExact = false)
            } else {
                CursorWordBounds(
                    word = snippet,
                    startIndex = start,
                    endIndex = end,
                    left = covered.minOf { it.left },
                    top = covered.minOf { it.top },
                    right = covered.maxOf { it.right },
                    bottom = covered.maxOf { it.bottom },
                    isExact = covered.all { it.isExact },
                )
            }
        }
    }
}
