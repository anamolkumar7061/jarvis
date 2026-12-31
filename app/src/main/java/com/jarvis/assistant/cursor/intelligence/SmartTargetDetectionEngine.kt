package com.jarvis.assistant.cursor.intelligence

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Build
import android.text.InputType
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.jarvis.assistant.agent.SensitiveActions

/**
 * Component #2 — Smart Target Detection Engine.
 * Inspects Accessibility windows & node hierarchies into typed [CursorTargetNode] models across
 * all 14 supported target categories while strictly filtering password / OS-sensitive windows
 * and Jarvis's own overlay windows.
 */
class SmartTargetDetectionEngine {

    data class DetectionCapture(
        val nodes: List<CursorTargetNode>,
        val hasDialogOrPopup: Boolean,
        val isKeyboardVisible: Boolean,
        val foregroundPackage: String,
        val activeWindowId: Int,
        val windowCount: Int,
        val layoutHash: Int,
        val scrollSignature: String,
        val screenSignature: String,
    )

    fun captureTargets(
        service: AccessibilityService,
        viewportWidth: Int,
        viewportHeight: Int,
        maxTargets: Int = 250,
    ): DetectionCapture {
        val windows = runCatching { service.windows }.getOrDefault(emptyList())
            .sortedByDescending { it.layer }

        val screenRect = Rect(
            0,
            0,
            viewportWidth.coerceAtLeast(1),
            viewportHeight.coerceAtLeast(1),
        )

        var hasKeyboard = false
        var hasDialog = false
        var activeWinId = -1
        var foregroundPkg = ""
        val collected = mutableListOf<CursorTargetNode>()
        val scrollSig = StringBuilder()

        for (w in windows) {
            if (w.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) continue
            if (w.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
                hasKeyboard = true
            }
            val root = w.root ?: continue
            val rootPkg = root.packageName?.toString().orEmpty()
            if (rootPkg == service.packageName) continue

            if (w.type == AccessibilityWindowInfo.TYPE_APPLICATION && (w.isActive || foregroundPkg.isEmpty())) {
                foregroundPkg = rootPkg
                activeWinId = w.id
            }

            if (w.type == AccessibilityWindowInfo.TYPE_SYSTEM ||
                w.title?.toString()?.contains("dialog", ignoreCase = true) == true ||
                w.title?.toString()?.contains("alert", ignoreCase = true) == true
            ) {
                hasDialog = true
            }

            if (containsPasswordOrSensitive(root)) continue

            walkNode(
                node = root,
                windowId = w.id,
                pkgFallback = rootPkg,
                screenRect = screenRect,
                parentSig = root.viewIdResourceName?.substringAfter(":id/").orEmpty(),
                depth = 0,
                maxTargets = maxTargets,
                out = collected,
                scrollSig = scrollSig,
                onDialogFound = { hasDialog = true },
            )
        }

        val layoutHash = computeLayoutHash(collected)
        val screenSig = buildString {
            append(foregroundPkg.ifBlank { "unknown" })
            append(':')
            append(activeWinId)
            append(':')
            append(collected.take(8).joinToString("|") { "${it.targetType.name}:${it.resourceId.ifBlank { it.primaryText.take(18) }}" })
        }

        return DetectionCapture(
            nodes = collected,
            hasDialogOrPopup = hasDialog,
            isKeyboardVisible = hasKeyboard,
            foregroundPackage = foregroundPkg,
            activeWindowId = activeWinId,
            windowCount = windows.size,
            layoutHash = layoutHash,
            scrollSignature = scrollSig.toString(),
            screenSignature = screenSig,
        )
    }

    private fun walkNode(
        node: AccessibilityNodeInfo,
        windowId: Int,
        pkgFallback: String,
        screenRect: Rect,
        parentSig: String,
        depth: Int,
        maxTargets: Int,
        out: MutableList<CursorTargetNode>,
        scrollSig: StringBuilder,
        onDialogFound: () -> Unit,
    ) {
        if (depth > 48 || out.size >= maxTargets) return
        if (!node.isVisibleToUser || isNodeSensitive(node)) return

        val bounds = Rect().also { node.getBoundsInScreen(it) }
        if (!bounds.isEmpty && Rect.intersects(bounds, screenRect)) {
            val cls = node.className?.toString().orEmpty()
            val clsShort = cls.substringAfterLast('.')
            if (clsShort.contains("Dialog", ignoreCase = true) || clsShort.contains("Popup", ignoreCase = true)) {
                onDialogFound()
            }

            val rawText = node.text?.toString()?.trim().orEmpty()
            val rawDesc = node.contentDescription?.toString()?.trim().orEmpty()
            val rawHint = node.hintText?.toString()?.trim().orEmpty()
            val resId = node.viewIdResourceName?.substringAfter(":id/").orEmpty()

            if (node.isScrollable) {
                scrollSig.append(resId.ifBlank { clsShort })
                    .append('@').append(bounds.top).append(',').append(bounds.bottom).append(';')
            }

            val isInteractiveOrReadable = node.isClickable || node.isLongClickable || node.isEditable ||
                node.isScrollable || node.isCheckable || rawText.isNotBlank() || rawDesc.isNotBlank() || rawHint.isNotBlank()

            if (isInteractiveOrReadable) {
                val type = classify(
                    className = cls,
                    text = rawText,
                    contentDesc = rawDesc,
                    hint = rawHint,
                    resourceId = resId,
                    isClickable = node.isClickable,
                    isEditable = node.isEditable,
                    isScrollable = node.isScrollable,
                    isCheckable = node.isCheckable,
                    isSelected = node.isSelected,
                )
                val index = out.size + 1
                out.add(
                    CursorTargetNode(
                        targetId = "node-$windowId-$index",
                        snapshotIndex = index,
                        packageName = node.packageName?.toString()?.ifBlank { pkgFallback } ?: pkgFallback,
                        windowId = windowId,
                        targetType = type,
                        label = rawText.take(120),
                        contentDescription = rawDesc.take(120),
                        hint = rawHint.take(80),
                        resourceId = resId.take(80),
                        className = clsShort.ifBlank { "View" },
                        bounds = Rect(bounds),
                        isVisible = node.isVisibleToUser,
                        isEnabled = node.isEnabled,
                        isClickable = node.isClickable,
                        isLongClickable = node.isLongClickable,
                        isEditable = node.isEditable,
                        isScrollable = node.isScrollable,
                        isCheckable = node.isCheckable,
                        isChecked = node.isChecked,
                        isFocused = node.isFocused,
                        isSelected = node.isSelected,
                        isSensitive = false,
                        textLength = rawText.length,
                        parentSignature = parentSig.take(60),
                    ),
                )
            }
        }

        val nextParent = node.viewIdResourceName?.substringAfter(":id/")?.ifBlank { parentSig } ?: parentSig
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            walkNode(child, windowId, pkgFallback, screenRect, nextParent, depth + 1, maxTargets, out, scrollSig, onDialogFound)
        }
    }

    companion object {
        private const val MAX_INSPECT = 3500

        /** Deterministic classification into all 14 [CursorTargetType] categories (pure JVM testable). */
        fun classify(
            className: String,
            text: String = "",
            contentDesc: String = "",
            hint: String = "",
            resourceId: String = "",
            isClickable: Boolean = false,
            isEditable: Boolean = false,
            isScrollable: Boolean = false,
            isCheckable: Boolean = false,
            isSelected: Boolean = false,
        ): CursorTargetType {
            val cls = className.lowercase()
            val combined = "$text $contentDesc $hint $resourceId".lowercase()

            return when {
                cls.contains("switch") || cls.contains("togglebutton") -> CursorTargetType.TOGGLE_SWITCH
                cls.contains("checkbox") || cls.contains("radiobutton") -> CursorTargetType.CHECKBOX
                isEditable && (SensitiveActions.looksLikeSearch(combined) || cls.contains("search")) -> CursorTargetType.SEARCH_BOX
                isEditable || cls.contains("edittext") || cls.contains("textfield") -> CursorTargetType.TEXT_FIELD
                cls.contains("popup") || cls.contains("dialog") || cls.contains("alertdialog") -> CursorTargetType.POPUP_OR_DIALOG
                cls.contains("menuitem") || cls.contains("menu") || resourceId.contains("menu", ignoreCase = true) -> CursorTargetType.MENU
                cls.contains("tab") || (isSelected && combined.contains("tab")) -> CursorTargetType.TAB
                cls.contains("recyclerview") || cls.contains("listview") || cls.contains("gridview") -> CursorTargetType.LIST
                cls.contains("scrollview") || cls.contains("viewpager") || (isScrollable && !isClickable) -> CursorTargetType.SCROLLABLE_AREA
                cls.contains("cardview") || resourceId.contains("card", ignoreCase = true) -> CursorTargetType.CARD
                cls.contains("imagebutton") || (cls.contains("imageview") && isClickable && text.isBlank()) -> CursorTargetType.ICON
                cls.contains("button") || cls.contains("chip") || cls.contains("floatingactionbutton") -> CursorTargetType.BUTTON
                text.contains("http://", ignoreCase = true) || text.contains("https://", ignoreCase = true) ||
                    resourceId.contains("link", ignoreCase = true) || cls.contains("url") -> CursorTargetType.LINK
                isCheckable -> CursorTargetType.CHECKBOX
                isClickable && text.isBlank() && contentDesc.isNotBlank() -> CursorTargetType.ICON
                isClickable && text.isNotBlank() -> CursorTargetType.BUTTON
                else -> CursorTargetType.TEXT_LABEL
            }
        }

        fun computeLayoutHash(nodes: List<CursorTargetNode>): Int {
            var h = 17
            nodes.take(40).forEach { n ->
                h = 31 * h + n.targetType.ordinal
                h = 31 * h + n.resourceId.hashCode()
                h = 31 * h + n.label.take(24).hashCode()
                h = 31 * h + (n.bounds.centerX() / 24)
                h = 31 * h + (n.bounds.centerY() / 24)
            }
            return h
        }

        private fun isNodeSensitive(node: AccessibilityNodeInfo): Boolean {
            val type = node.inputType
            val variation = type and InputType.TYPE_MASK_VARIATION
            val passwordInput = when (type and InputType.TYPE_MASK_CLASS) {
                InputType.TYPE_CLASS_TEXT -> variation in setOf(
                    InputType.TYPE_TEXT_VARIATION_PASSWORD,
                    InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                    InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
                )
                InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
                else -> false
            }
            return node.isPassword || passwordInput ||
                (Build.VERSION.SDK_INT >= 34 && node.isAccessibilityDataSensitive)
        }

        private fun containsPasswordOrSensitive(root: AccessibilityNodeInfo): Boolean {
            val queue = ArrayDeque<AccessibilityNodeInfo>()
            queue.add(root)
            var visited = 0
            while (queue.isNotEmpty() && visited < MAX_INSPECT) {
                val n = queue.removeLast()
                visited++
                if (isNodeSensitive(n)) return true
                for (i in 0 until n.childCount) n.getChild(i)?.let(queue::add)
            }
            return false
        }
    }
}
