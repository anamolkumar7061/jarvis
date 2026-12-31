package com.jarvis.assistant.cursor.intelligence

import com.jarvis.assistant.cursor.CursorActionState

/**
 * Component #3 — Target Prediction Engine.
 * Ranks visible [CursorTargetNode] candidates against the current task step, query, and safe
 * Cursor Memory history. Never generates random coordinates; requests re-detection when confidence
 * is low or a screen transition is pending.
 */
class TargetPredictionEngine(
    private val confidenceManager: CursorConfidenceManager,
) {

    fun predict(
        query: String,
        requestedAction: CursorActionState,
        candidates: List<CursorTargetNode>,
        context: ScreenContextState,
        contextFresh: Boolean,
        taskContext: CursorTaskContext?,
        memoryLookup: (CursorTargetNode) -> CursorMemoryEntry?,
    ): TargetPrediction {
        val activeQuery = taskContext?.currentStep?.targetQuery?.ifBlank { query } ?: query
        val activeAction = taskContext?.currentStep?.desiredAction ?: requestedAction

        if (taskContext?.waitingForScreenChange == true) {
            return TargetPrediction(
                target = null,
                query = activeQuery,
                confidence = CursorConfidenceScore(0f, CursorConfidenceLevel.LOW, listOf("awaiting_screen_transition")),
                detectionMethod = DetectionMethod.ACCESSIBILITY_TREE,
                reason = "Waiting for new screen before detecting '$activeQuery'",
                requiresAdditionalDetection = true,
                candidatesConsidered = candidates.size,
            )
        }

        val visibleValid = candidates.filter {
            !it.isSensitive && it.isVisible && !it.bounds.isEmpty && it.bounds.width() > 0 && it.bounds.height() > 0
        }
        if (visibleValid.isEmpty()) {
            return TargetPrediction(
                target = null,
                query = activeQuery,
                confidence = CursorConfidenceScore(0f, CursorConfidenceLevel.LOW, listOf("no_visible_targets")),
                detectionMethod = DetectionMethod.ACCESSIBILITY_TREE,
                reason = "No valid non-sensitive targets on current screen (${context.packageName})",
                requiresAdditionalDetection = true,
                candidatesConsidered = candidates.size,
            )
        }

        val scored = visibleValid.map { node ->
            val mem = memoryLookup(node)
            val conf = confidenceManager.score(node, activeQuery, activeAction, contextFresh, mem)
            val method = if (mem != null && mem.successCount > mem.failureCount && conf.score >= 0.7f) {
                DetectionMethod.MEMORY_ASSISTED
            } else {
                node.detectionMethod
            }
            Triple(node, conf, method)
        }.sortedWith(
            compareByDescending<Triple<CursorTargetNode, CursorConfidenceScore, DetectionMethod>> { it.second.score }
                .thenByDescending { it.first.isClickable || it.first.isEditable }
                .thenBy { it.first.bounds.width().toLong() * it.first.bounds.height() },
        )

        val best = scored.first()
        val lowConfidence = best.second.level == CursorConfidenceLevel.LOW || best.second.score < 0.45f
        return TargetPrediction(
            target = if (lowConfidence) null else best.first,
            query = activeQuery,
            confidence = best.second,
            detectionMethod = best.third,
            reason = if (lowConfidence) {
                "Top candidate '${best.first.primaryText}' scored ${"%.2f".format(best.second.score)}; re-detection needed"
            } else {
                "Predicted '${best.first.primaryText}' (${best.first.targetType.label}) for step '$activeQuery'"
            },
            requiresAdditionalDetection = lowConfidence || !contextFresh,
            candidatesConsidered = visibleValid.size,
        )
    }
}
