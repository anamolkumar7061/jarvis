package com.jarvis.assistant.cursor

import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo

enum class CursorInteractionType {
    HOVER,
    CLICK,
    DOUBLE_CLICK,
    LONG_PRESS,
    RIGHT_CLICK,
    TEXT_FOCUS,
    SCROLL,
    DRAG,
    WORD_NAV,
}

/**
 * Component #5 — Cursor Interaction Engine.
 * Guards real Accessibility node interactions (click/focus/selection/copy/paste) so the visual
 * cursor only animates after verifying target validity.
 */
class CursorInteractionEngine {

    fun isTargetValid(node: AccessibilityNodeInfo?): Boolean {
        if (node == null) return false
        return runCatching { node.refresh() && node.isVisibleToUser }.getOrDefault(false)
    }

    fun setSelection(node: AccessibilityNodeInfo?, start: Int, end: Int): Boolean {
        if (!isTargetValid(node) || node == null) return false
        val len = node.text?.length ?: return false
        val s = start.coerceIn(0, len)
        val e = end.coerceIn(s, len)
        val args = Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, s)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, e)
        }
        return runCatching { node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, args) }.getOrDefault(false)
    }

    fun selectAll(node: AccessibilityNodeInfo?): Boolean {
        val len = node?.text?.length ?: return false
        return setSelection(node, 0, len)
    }

    fun copy(node: AccessibilityNodeInfo?): Boolean {
        if (!isTargetValid(node) || node == null) return false
        return runCatching { node.performAction(AccessibilityNodeInfo.ACTION_COPY) }.getOrDefault(false)
    }

    fun paste(node: AccessibilityNodeInfo?): Boolean {
        if (!isTargetValid(node) || node == null) return false
        return runCatching { node.performAction(AccessibilityNodeInfo.ACTION_PASTE) }.getOrDefault(false)
    }

    fun soundFor(type: CursorInteractionType): CursorSoundEvent = when (type) {
        CursorInteractionType.HOVER -> CursorSoundEvent.HOVER
        CursorInteractionType.CLICK -> CursorSoundEvent.CLICK
        CursorInteractionType.DOUBLE_CLICK -> CursorSoundEvent.DOUBLE_CLICK
        CursorInteractionType.LONG_PRESS -> CursorSoundEvent.LONG_PRESS
        CursorInteractionType.RIGHT_CLICK -> CursorSoundEvent.RIGHT_CLICK
        CursorInteractionType.TEXT_FOCUS -> CursorSoundEvent.TYPING
        CursorInteractionType.SCROLL -> CursorSoundEvent.SCROLL
        CursorInteractionType.DRAG -> CursorSoundEvent.DRAG_START
        CursorInteractionType.WORD_NAV -> CursorSoundEvent.WORD_NAV
    }

    fun actionStateFor(type: CursorInteractionType): CursorActionState = when (type) {
        CursorInteractionType.HOVER -> CursorActionState.HOVERING
        CursorInteractionType.CLICK -> CursorActionState.CLICKING
        CursorInteractionType.DOUBLE_CLICK -> CursorActionState.DOUBLE_CLICKING
        CursorInteractionType.LONG_PRESS -> CursorActionState.LONG_PRESSING
        CursorInteractionType.RIGHT_CLICK -> CursorActionState.CLICKING
        CursorInteractionType.TEXT_FOCUS -> CursorActionState.TYPING
        CursorInteractionType.SCROLL -> CursorActionState.SCROLLING
        CursorInteractionType.DRAG -> CursorActionState.DRAGGING
        CursorInteractionType.WORD_NAV -> CursorActionState.WORD_NAV
    }
}
