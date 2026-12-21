package com.example.androidnative.accessibility

import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Native Accessibility text input controller supporting focus, set, append, replace,
 * clear, select all, and IME submit actions while blocking password/OTP logging or exfiltration.
 */
class TextInputController(
    private val tracker: WindowStateTracker,
) {
    fun inputText(node: AccessibilityNodeInfo?, text: String): Pair<Boolean, String> {
        if (node == null) return false to "No focused editable text field found."
        if (node.isPassword) {
            return false to "Refusing automated text capture/injection inside a password field for security."
        }
        tracker.markAgentAction()
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        val ok = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        return ok to if (ok) "Entered text (${text.length} chars)." else "Android rejected ACTION_SET_TEXT on this field."
    }

    fun appendText(node: AccessibilityNodeInfo?, textToAppend: String): Pair<Boolean, String> {
        if (node == null) return false to "No focused editable field."
        if (node.isPassword) return false to "Password fields are protected."
        val existing = node.text?.toString().orEmpty()
        return inputText(node, existing + textToAppend)
    }

    fun clearText(node: AccessibilityNodeInfo?): Pair<Boolean, String> {
        if (node == null) return false to "No focused editable field."
        if (node.isPassword) return false to "Password fields are protected."
        return inputText(node, "")
    }

    fun selectAll(node: AccessibilityNodeInfo?): Pair<Boolean, String> {
        if (node == null) return false to "No focused editable field."
        if (node.isPassword) return false to "Password fields are protected."
        val len = node.text?.length ?: 0
        val args = Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, len)
        }
        val ok = node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, args)
        return ok to if (ok) "Selected all text ($len chars)." else "Selection action not supported on this field."
    }

    fun submitImeAction(node: AccessibilityNodeInfo?): Pair<Boolean, String> {
        if (node == null) return false to "No focused field to submit."
        tracker.markAgentAction()
        val ok = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        } else {
            node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
        return ok to if (ok) "Triggered IME submit action." else "Field does not advertise IME enter action."
    }
}
