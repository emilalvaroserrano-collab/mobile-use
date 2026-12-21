package com.example.androidnative.accessibility

import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

data class NormalizedAccessibilityEvent(
    val type: Int,
    val typeLabel: String,
    val packageName: String,
    val className: String,
    val timestampMs: Long,
)

class AccessibilityEventMonitor {
    private val _events = MutableSharedFlow<NormalizedAccessibilityEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<NormalizedAccessibilityEvent> = _events.asSharedFlow()

    fun onEvent(event: AccessibilityEvent, tracker: WindowStateTracker) {
        val pkg = event.packageName?.toString().orEmpty()
        val cls = event.className?.toString().orEmpty()
        val label = when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                tracker.onWindowChanged(pkg, cls)
                "window_state_changed"
            }
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> {
                tracker.bumpVersion()
                "windows_changed"
            }
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> "window_content_changed"
            AccessibilityEvent.TYPE_VIEW_CLICKED -> {
                tracker.onUserInteractionEvent()
                "view_clicked"
            }
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> {
                tracker.onUserInteractionEvent()
                "view_scrolled"
            }
            AccessibilityEvent.TYPE_VIEW_FOCUSED -> "view_focused"
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> "view_text_changed"
            else -> "other_${event.eventType}"
        }

        _events.tryEmit(
            NormalizedAccessibilityEvent(
                type = event.eventType,
                typeLabel = label,
                packageName = pkg,
                className = cls,
                timestampMs = System.currentTimeMillis()
            )
        )
    }
}
