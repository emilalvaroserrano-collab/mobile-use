package com.example.androidnative.accessibility

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Parses the active Android Accessibility tree into a structured ScreenSnapshot
 * with temporary element IDs bound to the current screen version.
 * Password node contents are strictly masked and never exported.
 */
class AccessibilityNodeParser {
    private val lastNodeBounds = mutableMapOf<String, ElementBounds>()
    @Volatile
    private var lastSnapshotVersion: Long = -1L

    fun parse(
        root: AccessibilityNodeInfo?,
        windowState: WindowState,
        maxNodes: Int = 140,
    ): ScreenSnapshot {
        val elements = mutableListOf<UiElementNode>()
        lastNodeBounds.clear()
        lastSnapshotVersion = windowState.version

        if (root != null) {
            traverse(root, elements, maxNodes, depth = 0)
        }

        return ScreenSnapshot(
            screenId = windowState.screenId,
            version = windowState.version,
            packageName = root?.packageName?.toString().orEmpty().ifBlank { windowState.packageName },
            activityClassName = windowState.className,
            widthPx = windowState.widthPx,
            heightPx = windowState.heightPx,
            isSecureWindow = false,
            timestampMs = System.currentTimeMillis(),
            elements = elements
        )
    }

    fun findNodeByTempId(
        root: AccessibilityNodeInfo?,
        tempId: String,
        currentVersion: Long,
        maxNodes: Int = 140,
    ): AccessibilityNodeInfo? {
        if (root == null || currentVersion != lastSnapshotVersion) return null
        val targetIndex = tempId.removePrefix("el_").toIntOrNull() ?: return null
        val matches = mutableListOf<Pair<String, AccessibilityNodeInfo>>()
        collectNodes(root, matches, maxNodes, depth = 0)
        return matches.getOrNull(targetIndex)?.second
    }

    fun getBoundsForTempId(tempId: String, currentVersion: Long): ElementBounds? {
        if (currentVersion != lastSnapshotVersion) return null
        return lastNodeBounds[tempId]
    }

    fun findMatchingNodes(
        root: AccessibilityNodeInfo?,
        query: String,
        maxResults: Int = 15,
    ): List<Pair<UiElementNode, AccessibilityNodeInfo>> {
        if (root == null || query.isBlank()) return emptyList()
        val q = query.trim().lowercase()
        val results = mutableListOf<Pair<UiElementNode, AccessibilityNodeInfo>>()
        val rect = Rect()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var counter = 0
        var visited = 0
        while (queue.isNotEmpty() && visited < 220 && results.size < maxResults) {
            val node = queue.removeFirst()
            visited++
            val isPwd = node.isPassword
            val text = if (isPwd) "" else node.text?.toString().orEmpty()
            val desc = node.contentDescription?.toString().orEmpty()
            val resId = node.viewIdResourceName.orEmpty()
            val matches = text.lowercase().contains(q) ||
                desc.lowercase().contains(q) ||
                resId.lowercase().contains(q)

            if (matches) {
                node.getBoundsInScreen(rect)
                val ui = UiElementNode(
                    id = "el_${counter++}",
                    className = node.className?.toString().orEmpty(),
                    text = if (isPwd) "[REDACTED_PASSWORD]" else text.take(160),
                    contentDescription = desc.take(160),
                    viewId = resId,
                    bounds = ElementBounds(rect.left, rect.top, rect.right, rect.bottom),
                    clickable = node.isClickable,
                    scrollable = node.isScrollable,
                    editable = node.isEditable,
                    checkable = node.isCheckable,
                    checked = node.isChecked,
                    enabled = node.isEnabled,
                    focused = node.isFocused,
                    isPassword = isPwd
                )
                results.add(ui to node)
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.addLast(it) }
            }
        }
        return results
    }

    private fun traverse(
        node: AccessibilityNodeInfo,
        out: MutableList<UiElementNode>,
        maxNodes: Int,
        depth: Int,
    ) {
        if (out.size >= maxNodes || depth > 28) return
        val rect = Rect()
        node.getBoundsInScreen(rect)
        val isPwd = node.isPassword
        val text = if (isPwd) "" else node.text?.toString().orEmpty().trim()
        val desc = node.contentDescription?.toString().orEmpty().trim()
        val resId = node.viewIdResourceName.orEmpty()
        val interesting = node.isClickable ||
            node.isScrollable ||
            node.isEditable ||
            node.isCheckable ||
            text.isNotEmpty() ||
            desc.isNotEmpty()

        val hasSize = rect.width() > 0 && rect.height() > 0
        if (interesting && hasSize) {
            val id = "el_${out.size}"
            val bounds = ElementBounds(rect.left, rect.top, rect.right, rect.bottom)
            lastNodeBounds[id] = bounds
            out.add(
                UiElementNode(
                    id = id,
                    className = node.className?.toString().orEmpty(),
                    text = if (isPwd) "[REDACTED_PASSWORD]" else text.take(200),
                    contentDescription = desc.take(200),
                    viewId = resId,
                    bounds = bounds,
                    clickable = node.isClickable,
                    scrollable = node.isScrollable,
                    editable = node.isEditable,
                    checkable = node.isCheckable,
                    checked = node.isChecked,
                    enabled = node.isEnabled,
                    focused = node.isFocused,
                    isPassword = isPwd
                )
            )
        }

        for (i in 0 until node.childCount) {
            if (out.size >= maxNodes) break
            node.getChild(i)?.let { traverse(it, out, maxNodes, depth + 1) }
        }
    }

    private fun collectNodes(
        node: AccessibilityNodeInfo,
        out: MutableList<Pair<String, AccessibilityNodeInfo>>,
        maxNodes: Int,
        depth: Int,
    ) {
        if (out.size >= maxNodes || depth > 28) return
        val rect = Rect()
        node.getBoundsInScreen(rect)
        val text = if (node.isPassword) "" else node.text?.toString().orEmpty().trim()
        val desc = node.contentDescription?.toString().orEmpty().trim()
        val interesting = node.isClickable || node.isScrollable || node.isEditable ||
            node.isCheckable || text.isNotEmpty() || desc.isNotEmpty()
        if (interesting && rect.width() > 0 && rect.height() > 0) {
            out.add("el_${out.size}" to node)
        }
        for (i in 0 until node.childCount) {
            if (out.size >= maxNodes) break
            node.getChild(i)?.let { collectNodes(it, out, maxNodes, depth + 1) }
        }
    }
}
