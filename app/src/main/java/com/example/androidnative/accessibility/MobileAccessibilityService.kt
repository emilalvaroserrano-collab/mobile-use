package com.example.androidnative.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import com.example.core.diagnostics.DiagnosticsManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Native Android AccessibilityService powering Nova Live Mobile Control.
 * User must explicitly opt in via Android Accessibility Settings.
 */
class MobileAccessibilityService : AccessibilityService() {
    val tracker = WindowStateTracker()
    val parser = AccessibilityNodeParser()
    val eventMonitor = AccessibilityEventMonitor()
    lateinit var controller: AccessibilityController
        private set

    override fun onServiceConnected() {
        super.onServiceConnected()
        val gestures = GestureController(this, tracker)
        val textInput = TextInputController(tracker)
        controller = AccessibilityController(this, tracker, parser, gestures, textInput)
        _instance.value = this
        _isConnected.value = true
        DiagnosticsManager.log("INFO", "Accessibility", "MobileAccessibilityService connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        eventMonitor.onEvent(event, tracker)
    }

    override fun onInterrupt() {
        DiagnosticsManager.log("WARN", "Accessibility", "AccessibilityService interrupted")
    }

    override fun onUnbind(intent: Intent?): Boolean {
        _isConnected.value = false
        _instance.value = null
        DiagnosticsManager.log("INFO", "Accessibility", "MobileAccessibilityService unbound")
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        _isConnected.value = false
        _instance.value = null
        super.onDestroy()
    }

    companion object {
        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _instance = MutableStateFlow<MobileAccessibilityService?>(null)
        val instance: StateFlow<MobileAccessibilityService?> = _instance.asStateFlow()

        fun activeController(): AccessibilityController? = _instance.value?.controller
    }
}
