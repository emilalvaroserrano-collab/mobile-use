package com.example.core.diagnostics

import com.example.core.common.ConnectionState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DiagnosticEvent(
    val timestamp: String,
    val level: String,
    val tag: String,
    val message: String,
)

data class DiagnosticsSnapshot(
    val connectionState: ConnectionState = ConnectionState.DISCONNECTED,
    val activeSessionId: String = "none",
    val activeModel: String = "gemini-4-hydrogen",
    val lastLatencyMs: Long = 0L,
    val avgLatencyMs: Long = 0L,
    val audioFramesSent: Long = 0L,
    val audioChunksReceived: Long = 0L,
    val visionFramesSent: Long = 0L,
    val screenFramesSent: Long = 0L,
    val toolCallsExecuted: Long = 0L,
    val totalRequests: Long = 0L,
    val errorCount: Long = 0L,
    val logs: List<DiagnosticEvent> = emptyList(),
)

object DiagnosticsManager {
    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private val latencies = ArrayDeque<Long>()

    private val _snapshot = MutableStateFlow(DiagnosticsSnapshot())
    val snapshot: StateFlow<DiagnosticsSnapshot> = _snapshot.asStateFlow()

    fun setConnectionState(state: ConnectionState) {
        _snapshot.update { it.copy(connectionState = state) }
    }

    fun setSession(sessionId: String, model: String) {
        _snapshot.update { it.copy(activeSessionId = sessionId, activeModel = model) }
        log("INFO", "Session", "Session=$sessionId model=$model")
    }

    fun recordLatency(ms: Long) {
        latencies.addLast(ms)
        if (latencies.size > 30) latencies.removeFirst()
        val avg = if (latencies.isNotEmpty()) latencies.average().toLong() else ms
        _snapshot.update {
            it.copy(
                lastLatencyMs = ms,
                avgLatencyMs = avg,
                totalRequests = it.totalRequests + 1
            )
        }
    }

    fun incrementAudioSent() {
        _snapshot.update { it.copy(audioFramesSent = it.audioFramesSent + 1) }
    }

    fun incrementAudioReceived() {
        _snapshot.update { it.copy(audioChunksReceived = it.audioChunksReceived + 1) }
    }

    fun incrementVisionFrame() {
        _snapshot.update { it.copy(visionFramesSent = it.visionFramesSent + 1) }
    }

    fun incrementScreenFrame() {
        _snapshot.update { it.copy(screenFramesSent = it.screenFramesSent + 1) }
    }

    fun incrementToolCall() {
        _snapshot.update { it.copy(toolCallsExecuted = it.toolCallsExecuted + 1) }
    }

    fun log(level: String, tag: String, message: String) {
        val event = DiagnosticEvent(
            timestamp = timeFormat.format(Date()),
            level = level,
            tag = tag,
            message = message
        )
        _snapshot.update { current ->
            val updated = (listOf(event) + current.logs).take(120)
            current.copy(
                logs = updated,
                errorCount = if (level == "ERROR") current.errorCount + 1 else current.errorCount
            )
        }
    }

    fun exportReport(): String {
        val s = _snapshot.value
        val sb = StringBuilder()
        sb.appendLine("=== Nova Live Diagnostic Report ===")
        sb.appendLine("State: ${s.connectionState.label}")
        sb.appendLine("Session ID: ${s.activeSessionId}")
        sb.appendLine("Active Model: ${s.activeModel}")
        sb.appendLine("Last Latency: ${s.lastLatencyMs} ms (avg: ${s.avgLatencyMs} ms)")
        sb.appendLine("Total Requests: ${s.totalRequests} | Errors: ${s.errorCount}")
        sb.appendLine("Audio Sent: ${s.audioFramesSent} | Received: ${s.audioChunksReceived}")
        sb.appendLine("Camera Frames: ${s.visionFramesSent} | Screen Frames: ${s.screenFramesSent}")
        sb.appendLine("Tool Calls: ${s.toolCallsExecuted}")
        sb.appendLine("--- Recent Logs ---")
        s.logs.forEach {
            sb.appendLine("[${it.timestamp}] ${it.level}/${it.tag}: ${it.message}")
        }
        return sb.toString()
    }
}
