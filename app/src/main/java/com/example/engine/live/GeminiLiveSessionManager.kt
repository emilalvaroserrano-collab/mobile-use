package com.example.engine.live

import android.graphics.Bitmap
import android.util.Log
import com.example.core.common.ConnectionState
import com.example.core.diagnostics.DiagnosticsManager
import com.example.engine.audio.FullDuplexAudioEngine
import com.example.engine.tools.ToolRegistry
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.FunctionResponsePart
import com.google.firebase.ai.type.InlineData
import com.google.firebase.ai.type.LiveServerContent
import com.google.firebase.ai.type.LiveServerToolCall
import com.google.firebase.ai.type.LiveSession
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.liveGenerationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.UUID

private const val TAG = "GeminiLiveSession"

data class LiveUiState(
    val connectionState: ConnectionState = ConnectionState.DISCONNECTED,
    val inputCaption: String = "",
    val outputCaption: String = "",
    val activeToolName: String? = null,
    val errorMessage: String? = null,
    val sessionId: String? = null,
    val modelName: String = "gemini-4-live",
)

@OptIn(PublicPreviewAPI::class)
class GeminiLiveSessionManager(
    private val audioEngine: FullDuplexAudioEngine,
    private val toolRegistry: ToolRegistry,
) {
    private val _state = MutableStateFlow(LiveUiState())
    val state: StateFlow<LiveUiState> = _state.asStateFlow()

    private var liveSession: LiveSession? = null
    private var receiveJob: Job? = null
    private var activeConversationId: String? = null
    private var activeDisabledTools: Set<String> = emptySet()

    fun startSession(
        scope: CoroutineScope,
        conversationId: String?,
        voiceName: String,
        systemInstruction: String,
        disabledTools: Set<String>,
        echoCancellation: Boolean,
        noiseSuppression: Boolean,
        onTranscriptFinalized: (userText: String, modelText: String) -> Unit,
    ) {
        stopSession()
        activeConversationId = conversationId
        activeDisabledTools = disabledTools
        val sessionId = "live_${UUID.randomUUID().toString().take(8)}"
        val modelName = "gemini-4-live"

        _state.value = LiveUiState(
            connectionState = ConnectionState.CONNECTING,
            sessionId = sessionId,
            modelName = modelName,
            errorMessage = null
        )
        DiagnosticsManager.setConnectionState(ConnectionState.CONNECTING)
        DiagnosticsManager.setSession(sessionId, modelName)

        receiveJob = scope.launch(Dispatchers.IO) {
            try {
                val tool = toolRegistry.toFirebaseTool(disabledTools)
                val liveModel = Firebase.ai.liveModel(
                    modelName = modelName,
                    generationConfig = liveGenerationConfig {
                        responseModality = ResponseModality.AUDIO
                        speechConfig = SpeechConfig(voice = Voice(voiceName.ifBlank { "Bodi" }))
                    },
                    systemInstruction = if (systemInstruction.isNotBlank()) {
                        content { text(systemInstruction) }
                    } else null,
                    tools = tool?.let { listOf(it) }
                )

                val session = liveModel.connect()
                liveSession = session
                _state.value = _state.value.copy(connectionState = ConnectionState.LISTENING)
                DiagnosticsManager.setConnectionState(ConnectionState.LISTENING)

                // Start bidirectional full-duplex microphone stream
                val micStarted = audioEngine.startCapture(
                    scope = this,
                    echoCancellation = echoCancellation,
                    noiseSuppression = noiseSuppression,
                    onPcmChunk = { pcm ->
                        launch(Dispatchers.IO) {
                            runCatching {
                                session.sendAudioRealtime(
                                    InlineData(data = pcm, mimeType = "audio/pcm;rate=16000")
                                )
                            }
                        }
                    }
                )
                if (!micStarted) {
                    DiagnosticsManager.log("WARN", "LiveAudio", "Microphone capture could not start (check permission)")
                }

                val currentInput = StringBuilder()
                val currentOutput = StringBuilder()

                session.receive().collect { message ->
                    when (message) {
                        is LiveServerContent -> {
                            if (message.interrupted) {
                                audioEngine.interruptPlayback()
                                _state.value = _state.value.copy(connectionState = ConnectionState.LISTENING)
                                DiagnosticsManager.setConnectionState(ConnectionState.LISTENING)
                            }

                            message.inputTranscription?.text?.let { t ->
                                if (t.isNotBlank()) {
                                    currentInput.append(t)
                                    _state.value = _state.value.copy(inputCaption = currentInput.toString().trim())
                                }
                            }
                            message.outputTranscription?.text?.let { t ->
                                if (t.isNotBlank()) {
                                    currentOutput.append(t)
                                    _state.value = _state.value.copy(outputCaption = currentOutput.toString().trim())
                                }
                            }

                            message.content?.parts?.forEach { part ->
                                if (part is com.google.firebase.ai.type.InlineDataPart &&
                                    part.mimeType.startsWith("audio/")
                                ) {
                                    _state.value = _state.value.copy(connectionState = ConnectionState.SPEAKING)
                                    DiagnosticsManager.setConnectionState(ConnectionState.SPEAKING)
                                    audioEngine.playPcmChunk(part.inlineData)
                                } else if (part is com.google.firebase.ai.type.TextPart) {
                                    if (part.text.isNotBlank() && currentOutput.isEmpty()) {
                                        currentOutput.append(part.text)
                                        _state.value = _state.value.copy(outputCaption = currentOutput.toString().trim())
                                    }
                                }
                            }

                            if (message.turnComplete) {
                                val u = currentInput.toString().trim()
                                val m = currentOutput.toString().trim()
                                if (u.isNotEmpty() || m.isNotEmpty()) {
                                    onTranscriptFinalized(u, m)
                                }
                                currentInput.clear()
                                currentOutput.clear()
                                _state.value = _state.value.copy(
                                    connectionState = ConnectionState.LISTENING,
                                    activeToolName = null
                                )
                                DiagnosticsManager.setConnectionState(ConnectionState.LISTENING)
                            }
                        }

                        is LiveServerToolCall -> {
                            val calls = message.functionCalls
                            if (calls.isNotEmpty()) {
                                _state.value = _state.value.copy(
                                    connectionState = ConnectionState.EXECUTING_TOOL,
                                    activeToolName = calls.first().name
                                )
                                DiagnosticsManager.setConnectionState(ConnectionState.EXECUTING_TOOL)
                                val responses = calls.map { fc ->
                                    val argsMap = fc.args.mapValues { it.value.toString().trim('"') }
                                    val res = toolRegistry.execute(
                                        toolName = fc.name,
                                        args = argsMap,
                                        conversationId = activeConversationId,
                                        disabledTools = activeDisabledTools
                                    )
                                    FunctionResponsePart(
                                        name = fc.name,
                                        id = fc.id,
                                        response = buildJsonObject {
                                            put("ok", JsonPrimitive(res.success))
                                            put("summary", JsonPrimitive(res.summary))
                                            put(
                                                "data",
                                                JsonPrimitive(runCatching { JSONObject(res.data).toString() }.getOrDefault(res.summary))
                                            )
                                        }
                                    )
                                }
                                session.sendFunctionResponse(responses)
                                _state.value = _state.value.copy(
                                    connectionState = ConnectionState.PROCESSING,
                                    activeToolName = null
                                )
                                DiagnosticsManager.setConnectionState(ConnectionState.PROCESSING)
                            }
                        }

                        else -> Unit
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Gemini Live session error", e)
                val msg = e.localizedMessage ?: "Live session disconnected unexpectedly."
                DiagnosticsManager.log("ERROR", "GeminiLive", msg)
                DiagnosticsManager.setConnectionState(ConnectionState.ERROR)
                _state.value = _state.value.copy(
                    connectionState = ConnectionState.ERROR,
                    errorMessage = msg
                )
            }
        }
    }

    fun sendVisualFrame(scope: CoroutineScope, bitmap: Bitmap, jpegQuality: Int = 70) {
        val session = liveSession ?: return
        scope.launch(Dispatchers.IO) {
            runCatching {
                val out = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, jpegQuality.coerceIn(30, 95), out)
                session.sendVideoRealtime(InlineData(data = out.toByteArray(), mimeType = "image/jpeg"))
            }
        }
    }

    fun isSessionActive(): Boolean = liveSession != null

    fun pushSystemUpdate(scope: CoroutineScope, message: String) {
        val session = liveSession ?: return
        scope.launch(Dispatchers.IO) {
            runCatching {
                session.send(message)
            }
        }
    }

    fun sendTextPrompt(scope: CoroutineScope, text: String) {
        val session = liveSession ?: return
        scope.launch(Dispatchers.IO) {
            runCatching {
                session.send(text)
            }
        }
    }

    fun interruptAssistant() {
        audioEngine.interruptPlayback()
        _state.value = _state.value.copy(connectionState = ConnectionState.LISTENING)
        DiagnosticsManager.setConnectionState(ConnectionState.LISTENING)
    }

    fun stopSession() {
        receiveJob?.cancel()
        receiveJob = null
        val old = liveSession
        liveSession = null
        if (old != null) {
            CoroutineScope(Dispatchers.IO).launch {
                runCatching { old.close() }
            }
        }
        audioEngine.releaseAll()
        _state.value = LiveUiState(connectionState = ConnectionState.DISCONNECTED)
        DiagnosticsManager.setConnectionState(ConnectionState.DISCONNECTED)
    }
}
