package com.example.androidnative.accessibility

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicLong

/**
 * Tracks active foreground window metadata, monotonically increasing screen version numbers,
 * and temporary screen IDs so stale coordinates and node IDs are rejected after screen transitions.
 */
class WindowStateTracker {
    private val versionCounter = AtomicLong(0L)
    private val _windowState = MutableStateFlow(WindowState())
    val windowState: StateFlow<WindowState> = _windowState.asStateFlow()

    @Volatile
    private var lastAgentActionMs: Long = 0L

    @Volatile
    private var lastManualInteractionMs: Long = 0L

    fun updateResolution(widthPx: Int, heightPx: Int) {
        if (widthPx <= 0 || heightPx <= 0) return
        val current = _windowState.value
        if (current.widthPx != widthPx || current.heightPx != heightPx) {
            _windowState.value = current.copy(widthPx = widthPx, heightPx = heightPx)
        }
    }

    fun onWindowChanged(packageName: String, className: String): WindowState {
        val current = _windowState.value
        val changed = packageName.isNotBlank() &&
            (packageName != current.packageName || className != current.className)
        return if (changed) {
            val nextV = versionCounter.incrementAndGet()
            val next = current.copy(
                screenId = "screen_$nextV",
                version = nextV,
                packageName = packageName,
                className = className,
                updatedAtMs = System.currentTimeMillis()
            )
            _windowState.value = next
            next
        } else {
            current
        }
    }

    fun bumpVersion(): WindowState {
        val nextV = versionCounter.incrementAndGet()
        val next = _windowState.value.copy(
            screenId = "screen_$nextV",
            version = nextV,
            updatedAtMs = System.currentTimeMillis()
        )
        _windowState.value = next
        return next
    }

    fun currentScreenId(): String = _windowState.value.screenId
    fun currentVersion(): Long = _windowState.value.version

    fun isScreenIdFresh(expectedScreenId: String?): Boolean {
        if (expectedScreenId.isNullOrBlank()) return true
        return expectedScreenId == _windowState.value.screenId
    }

    fun markAgentAction() {
        lastAgentActionMs = System.currentTimeMillis()
    }

    fun onUserInteractionEvent() {
        val now = System.currentTimeMillis()
        // Ignore events triggered within 500ms of an agent-dispatched gesture
        if (now - lastAgentActionMs > 500L) {
            lastManualInteractionMs = now
        }
    }

    fun wasUserRecentlyInteracting(windowMs: Long = 2_500L): Boolean =
        (System.currentTimeMillis() - lastManualInteractionMs) < windowMs
}
