package com.jarvis.assistant.cursor.intelligence

import com.jarvis.assistant.cursor.CursorActionState

/**
 * Component #12 — Cursor Confidence Manager.
 * Produces calibrated [0f..1f] confidence scores based on label/resourceId agreement,
 * visibility, enabled state, coordinate freshness, fallback penalty, and Cursor Memory track record.
 */
class CursorConfidenceManager {

    fun score(
        target: CursorTargetNode?,
        query: String,
        requestedAction: CursorActionState,
        contextFresh: Boolean,
        memoryEntry: CursorMemoryEntry? = null,
    ): CursorConfidenceScore {
        if (target == null) {
            return CursorConfidenceScore(0f, CursorConfidenceLevel.LOW, listOf("no_target_candidate"))
        }

        val factors = mutableListOf<String>()
        var s = 0.25f

        val q = query.trim().lowercase()
        val labelL = target.label.trim().lowercase()
        val descL = target.contentDescription.trim().lowercase()
        val hintL = target.hint.trim().lowercase()
        val resL = target.resourceId.trim().lowercase()

        when {
            q.isEmpty() -> {
                s += 0.15f
                factors += "generic_target"
            }
            labelL == q || descL == q -> {
                s += 0.42f
                factors += "exact_label_match"
            }
            labelL.startsWith(q) || descL.startsWith(q) || resL == q -> {
                s += 0.34f
                factors += "prefix_or_id_match"
            }
            labelL.contains(q) || descL.contains(q) || hintL.contains(q) || resL.contains(q) -> {
                s += 0.25f
                factors += "substring_match"
            }
            else -> {
                // Token overlap score
                val qTokens = q.split(Regex("\\s+")).filter { it.length >= 2 }
                val combined = "$labelL $descL $hintL $resL"
                val matched = qTokens.count { combined.contains(it) }
                if (qTokens.isNotEmpty() && matched > 0) {
                    val ratio = matched.toFloat() / qTokens.size
                    s += 0.22f * ratio
                    factors += "token_overlap($matched/${qTokens.size})"
                } else {
                    s -= 0.12f
                    factors += "weak_text_match"
                }
            }
        }

        if (target.isVisible && target.isEnabled && !target.bounds.isEmpty) {
            s += 0.15f
            factors += "visible_enabled_bounds"
        } else {
            s -= 0.30f
            factors += "invalid_or_disabled"
        }

        // Interaction capability fit
        val actionFit = when (requestedAction) {
            CursorActionState.TYPING -> target.isEditable
            CursorActionState.SCROLLING -> target.isScrollable
            CursorActionState.LONG_PRESSING -> target.isLongClickable || target.isClickable
            CursorActionState.CLICKING, CursorActionState.DOUBLE_CLICKING ->
                target.isClickable || target.targetType in setOf(
                    CursorTargetType.BUTTON,
                    CursorTargetType.ICON,
                    CursorTargetType.TAB,
                    CursorTargetType.CHECKBOX,
                    CursorTargetType.TOGGLE_SWITCH,
                    CursorTargetType.MENU,
                    CursorTargetType.CARD,
                    CursorTargetType.LINK,
                )
            else -> true
        }
        if (actionFit) {
            s += 0.10f
            factors += "action_capability_match"
        } else {
            s -= 0.12f
            factors += "action_capability_mismatch"
        }

        if (!contextFresh) {
            s -= 0.22f
            factors += "stale_context_penalty"
        } else {
            s += 0.05f
            factors += "fresh_context"
        }

        if (target.detectionMethod == DetectionMethod.WORD_SPAN_ESTIMATED) {
            s -= 0.15f
            factors += "fallback_bounds_penalty"
        }

        if (memoryEntry != null) {
            val total = memoryEntry.successCount + memoryEntry.failureCount
            if (total > 0) {
                val rate = memoryEntry.successCount.toFloat() / total
                val boost = (rate - 0.5f) * 0.16f
                s += boost
                factors += "memory_bias(${memoryEntry.successCount}/${total})"
            }
        }

        val clamped = s.coerceIn(0f, 1f)
        val level = when {
            clamped >= 0.72f -> CursorConfidenceLevel.HIGH
            clamped >= 0.45f -> CursorConfidenceLevel.MEDIUM
            else -> CursorConfidenceLevel.LOW
        }
        return CursorConfidenceScore(clamped, level, factors)
    }
}
