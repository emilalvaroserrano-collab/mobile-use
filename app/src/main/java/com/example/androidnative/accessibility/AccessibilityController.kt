package com.example.androidnative.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.res.Resources
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo

/**
 * High-level facade over Android AccessibilityService providing hybrid screen snapshots,
 * node interaction (preferred over raw coordinates), gesture fallback, text input, and global navigation.
 */
class AccessibilityController(
    private val service: AccessibilityService,
    val tracker: WindowStateTracker,
    val parser: AccessibilityNodeParser,
    val gestures: GestureController,
    val textInput: TextInputController,
) {
    private fun refreshDisplaySize() {
        val dm = Resources.getSystem().displayMetrics
        tracker.updateResolution(dm.widthPixels, dm.heightPixels)
    }

    fun captureScreenSnapshot(maxNodes: Int = 120): ScreenSnapshot {
        refreshDisplaySize()
        val root = service.rootInActiveWindow
        return parser.parse(root, tracker.windowState.value, maxNodes)
    }

    fun captureWindowSummary(): WindowState {
        refreshDisplaySize()
        val root = service.rootInActiveWindow
        val pkg = root?.packageName?.toString().orEmpty()
        if (pkg.isNotBlank()) tracker.onWindowChanged(pkg, tracker.windowState.value.className)
        return tracker.windowState.value
    }

    fun findUiElements(query: String): List<UiElementNode> =
        parser.findMatchingNodes(service.rootInActiveWindow, query).map { it.first }

    fun findFocusedEditableNode(): AccessibilityNodeInfo? {
        val root = service.rootInActiveWindow ?: return null
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (focused != null && focused.isEditable) return focused
        // BFS fallback for first visible editable node
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 150) {
            val n = queue.removeFirst()
            visited++
            if (n.isEditable && n.isVisibleToUser) return n
            for (i in 0 until n.childCount) n.getChild(i)?.let { queue.addLast(it) }
        }
        return null
    }

    fun clickElementById(elementId: String, expectedScreenId: String? = null): Pair<Boolean, String> {
        if (!tracker.isScreenIdFresh(expectedScreenId)) {
            return false to "Rejected: screen changed since snapshot ($expectedScreenId != ${tracker.currentScreenId()})."
        }
        val root = service.rootInActiveWindow ?: return false to "No active window."
        val node = parser.findNodeByTempId(root, elementId, tracker.currentVersion())
            ?: return false to "Element '$elementId' not found on current screen. Refresh snapshot."
        tracker.markAgentAction()
        var target: AccessibilityNodeInfo? = node
        var depth = 0
        while (target != null && depth < 5) {
            if (target.isClickable && target.isEnabled) {
                val ok = target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                if (ok) return true to "Clicked $elementId via Accessibility node action."
            }
            target = target.parent
            depth++
        }
        return false to "Element '$elementId' is not clickable via node action; try tap fallback."
    }

    fun clickElementByText(query: String): Pair<Boolean, String> {
        val matches = parser.findMatchingNodes(service.rootInActiveWindow, query, maxResults = 5)
        if (matches.isEmpty()) return false to "No element matching '$query' found."
        tracker.markAgentAction()
        for ((ui, node) in matches) {
            var target: AccessibilityNodeInfo? = node
            var depth = 0
            while (target != null && depth < 5) {
                if (target.isClickable && target.isEnabled) {
                    if (target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                        return true to "Clicked '${ui.label}' (${ui.id})."
                    }
                }
                target = target.parent
                depth++
            }
        }
        return false to "Found matching element for '$query' but no clickable ancestor."
    }

    fun scrollElement(direction: String): Pair<Boolean, String> {
        val root = service.rootInActiveWindow ?: return false to "No active window."
        val forward = direction.lowercase() in listOf("down", "right", "forward", "next")
        val action = if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 180) {
            val node = queue.removeFirst()
            visited++
            if (node.isScrollable) {
                tracker.markAgentAction()
                val ok = node.performAction(action)
                if (ok) return true to "Scrolled $direction via Accessibility node."
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let { queue.addLast(it) }
        }
        return false to "No scrollable Accessibility container found; use swipe gesture fallback."
    }

    fun performGlobal(actionName: String): Pair<Boolean, String> {
        tracker.markAgentAction()
        val actionId = when (actionName.lowercase()) {
            "back", "press_back" -> AccessibilityService.GLOBAL_ACTION_BACK
            "home", "press_home" -> AccessibilityService.GLOBAL_ACTION_HOME
            "recents", "open_recents" -> AccessibilityService.GLOBAL_ACTION_RECENTS
            "notifications", "open_notifications" -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
            "quick_settings", "open_quick_settings" -> AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS
            "power_dialog" -> AccessibilityService.GLOBAL_ACTION_POWER_DIALOG
            "dismiss_dialog" -> AccessibilityService.GLOBAL_ACTION_BACK
            "split_screen" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                AccessibilityService.GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN
            } else return false to "Split screen not supported on this Android version."
            else -> return false to "Unknown global action: $actionName"
        }
        val ok = service.performGlobalAction(actionId)
        return ok to if (ok) "Performed global action: $actionName" else "Global action failed: $actionName"
    }
}
