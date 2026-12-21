package com.example.features.chat

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.core.common.ConnectionState
import com.example.core.common.GroundingSource
import com.example.core.common.MemoryCategory
import com.example.core.common.MessageModality
import com.example.core.common.ThemeMode
import com.example.core.common.UiState
import com.example.core.database.ChatMessage
import com.example.core.database.Conversation
import com.example.core.database.NoteItem
import com.example.core.database.NovaRepository
import com.example.core.database.ReminderItem
import com.example.core.database.ToolExecutionLog
import com.example.core.database.UserMemory
import com.example.core.database.UserProfile
import com.example.core.diagnostics.DiagnosticsManager
import com.example.core.settings.LocalDeviceSettings
import com.example.core.settings.SettingsStore
import com.example.engine.ai.AttachedDocument
import com.example.engine.ai.NovaAiEngine
import com.example.engine.audio.FullDuplexAudioEngine
import com.example.engine.live.GeminiLiveSessionManager
import com.example.engine.live.LiveUiState
import com.example.engine.screen.ScreenCaptureEngine
import com.example.agents.AgentOrchestrator
import com.example.agents.SpecialistWorkerRunner
import com.example.androidnative.application.ApplicationManager
import com.example.androidnative.privileged.PrivilegedOperationManager
import com.example.core.database.NovaRoomDatabase
import com.example.core.permissions.PermissionManager
import com.example.core.security.SecureCredentialStore
import com.example.engine.tools.AgentToolRegistrations
import com.example.engine.tools.NativeToolExecutors
import com.example.engine.tools.ToolDefinition
import com.example.engine.tools.ToolRegistry
import com.example.engine.vision.CameraVisionEngine
import com.example.execution.ActionAuthorizationEngine
import com.example.execution.ActivityLogManager
import com.example.execution.TaskManager
import com.example.knowledge.KnowledgeBaseRepository
import com.example.providers.ProviderConfigStore
import com.example.providers.ProviderRouter
import com.example.services.FloatingOrbService
import com.example.services.LiveSessionService
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.content
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

data class ChatComposerState(
    val text: String = "",
    val selectedImages: List<Bitmap> = emptyList(),
    val attachedDocument: AttachedDocument? = null,
    val isRecordingVoice: Boolean = false,
    val isGenerating: Boolean = false,
    val streamingText: String = "",
    val activeToolStatus: String? = null,
    val errorBanner: String? = null,
    val searchQuery: String = "",
    val showArchived: Boolean = false,
    val connectionTestResult: String? = null,
    val infoBanner: String? = null,
)

class NovaViewModel(
    private val appContext: Context,
    val repository: NovaRepository,
    val settingsStore: SettingsStore,
) : ViewModel() {

    val audioEngine = FullDuplexAudioEngine(appContext)
    val cameraEngine = CameraVisionEngine()
    val screenEngine = ScreenCaptureEngine(appContext)
    val toolRegistry = ToolRegistry(repository)

    // Mobile-Use & Multi-Model Orchestration Layer
    val permissionManager = PermissionManager(appContext)
    val credentialStore = SecureCredentialStore(appContext)
    val providerConfigStore = ProviderConfigStore(appContext, credentialStore)
    val providerRouter = ProviderRouter(providerConfigStore)
    val applicationManager = ApplicationManager(appContext)
    val privilegedManager = PrivilegedOperationManager(appContext)
    val authorizationEngine = ActionAuthorizationEngine()
    private val roomDb = NovaRoomDatabase.getInstance(appContext)
    val knowledgeBase = KnowledgeBaseRepository(roomDb.knowledgeDao())
    val activityLog = ActivityLogManager(roomDb.agentOpsDao(), viewModelScope)
    val taskManager = TaskManager(roomDb.agentOpsDao(), viewModelScope, activityLog)
    lateinit var orchestrator: AgentOrchestrator
        private set

    private lateinit var aiEngine: NovaAiEngine
    val liveSessionManager: GeminiLiveSessionManager

    private var activeGenerationJob: Job? = null
    private var lastDocumentRef: AttachedDocument? = null

    private val _composer = MutableStateFlow(ChatComposerState())
    val composer: StateFlow<ChatComposerState> = _composer.asStateFlow()

    private val _activeConversationId = MutableStateFlow<String?>(null)
    val activeConversationId: StateFlow<String?> = _activeConversationId.asStateFlow()

    private val _isLiveScreenOpen = MutableStateFlow(false)
    val isLiveScreenOpen: StateFlow<Boolean> = _isLiveScreenOpen.asStateFlow()

    private val _isCameraPreviewEnabled = MutableStateFlow(false)
    val isCameraPreviewEnabled: StateFlow<Boolean> = _isCameraPreviewEnabled.asStateFlow()

    private val _isCaptionsEnabled = MutableStateFlow(true)
    val isCaptionsEnabled: StateFlow<Boolean> = _isCaptionsEnabled.asStateFlow()

    val liveState: StateFlow<LiveUiState>

    val localSettings: StateFlow<LocalDeviceSettings> = settingsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), LocalDeviceSettings())

    val userProfile: StateFlow<UserProfile?> = repository.observeUserProfile()
        .catch { error ->
            if (isPureCancellation(error)) throw error
            emit(null)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val conversationsState: StateFlow<UiState<List<Conversation>>> = repository.observeConversations()
        .map<List<Conversation>, UiState<List<Conversation>>> { UiState.Success(it) }
        .catch { error ->
            val fsError = findFirestoreError(error)
            if (fsError == null && error is CancellationException) throw error
            emit(UiState.Error((fsError ?: error).message ?: "Failed to load conversations"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    @Suppress("OPT_IN_USAGE")
    val messagesState: StateFlow<UiState<List<ChatMessage>>> = _activeConversationId
        .flatMapLatest { convId ->
            if (convId.isNullOrBlank()) {
                flowOf(UiState.Success(emptyList()))
            } else {
                repository.observeMessages(convId)
                    .map<List<ChatMessage>, UiState<List<ChatMessage>>> { UiState.Success(it) }
                    .catch { error ->
                        val fsError = findFirestoreError(error)
                        if (fsError == null && error is CancellationException) throw error
                        emit(UiState.Error((fsError ?: error).message ?: "Failed to load messages"))
                    }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Success(emptyList()))

    val memories: StateFlow<List<UserMemory>> = repository.observeMemories()
        .catch { error -> if (isPureCancellation(error)) throw error; emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val notes: StateFlow<List<NoteItem>> = repository.observeNotes()
        .catch { error -> if (isPureCancellation(error)) throw error; emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val reminders: StateFlow<List<ReminderItem>> = repository.observeReminders()
        .catch { error -> if (isPureCancellation(error)) throw error; emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val toolLogs: StateFlow<List<ToolExecutionLog>> = repository.observeToolLogs()
        .catch { error -> if (isPureCancellation(error)) throw error; emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val registeredTools: List<ToolDefinition>

    init {
        aiEngine = NovaAiEngine(toolRegistry)
        val executors = NativeToolExecutors(
            context = appContext,
            repository = repository,
            onSearchWeb = { query ->
                val res = aiEngine.searchWebGrounded(query, activeSystemInstruction())
                true to mapOf(
                    "answer" to res.text,
                    "sources" to res.sources.map { mapOf("title" to it.title, "url" to it.url) },
                    "summary" to "Found ${res.sources.size} web source(s)"
                )
            },
            onLatestCameraFrame = { cameraEngine.latestFrame.value },
            onLatestScreenFrame = { screenEngine.latestFrame.value },
            onAnalyzeImage = { bmp, question ->
                val answer = aiEngine.analyzeImage(bmp, question)
                true to mapOf("description" to answer, "summary" to answer.take(120))
            },
            onReadDocumentText = { instruction ->
                val doc = lastDocumentRef ?: _composer.value.attachedDocument
                if (doc == null) false to mapOf("error" to "No document is currently attached.")
                else {
                    val preview = doc.textPreview ?: "Binary file ${doc.fileName} (${doc.mimeType}, ${doc.bytes.size} bytes)"
                    true to mapOf("fileName" to doc.fileName, "instruction" to instruction, "content" to preview.take(4000), "summary" to "Read ${doc.fileName}")
                }
            }
        )
        executors.registerAll(toolRegistry)

        val workerRunner = SpecialistWorkerRunner(
            providerRouter = providerRouter,
            toolRegistry = toolRegistry,
            knowledgeBase = knowledgeBase,
            applicationManager = applicationManager,
            authorizationEngine = authorizationEngine,
            taskManager = taskManager,
            activityLog = activityLog
        )
        orchestrator = AgentOrchestrator(
            scope = viewModelScope,
            taskManager = taskManager,
            workerRunner = workerRunner,
            authorizationEngine = authorizationEngine,
            activityLog = activityLog,
            onLiveUpdate = { updateText ->
                if (liveSessionManager.isSessionActive()) {
                    liveSessionManager.pushSystemUpdate(viewModelScope, updateText)
                }
                FloatingOrbService.updateStatus(
                    label = taskManager.activeTask()?.let { "${it.progressPercent}% • ${it.workerRole.displayName}" } ?: "Ready",
                    isBusy = taskManager.activeTask() != null
                )
            }
        )

        val agentTools = AgentToolRegistrations(
            permissionManager = permissionManager,
            applicationManager = applicationManager,
            privilegedManager = privilegedManager,
            knowledgeBase = knowledgeBase,
            taskManager = taskManager,
            orchestrator = { orchestrator },
            latestScreenFrame = { screenEngine.latestFrame.value },
            analyzeImage = { bmp, question -> aiEngine.analyzeImage(bmp, question) },
            disabledToolsProvider = { localSettings.value.disabledTools + permissionManager.unavailableTools() }
        )
        agentTools.registerAll(toolRegistry)

        registeredTools = toolRegistry.allDefinitions()
        liveSessionManager = GeminiLiveSessionManager(audioEngine, toolRegistry)
        liveState = liveSessionManager.state

        permissionManager.attachScreenShareProvider { screenEngine.isSharing.value }
        FloatingOrbService.onEmergencyStopCallback = { orchestrator.emergencyStop() }

        viewModelScope.launch {
            knowledgeBase.ensureSeeded()
            permissionManager.refresh()
            repository.ensureUserProfile(appContext.getString(R.string.default_system_instruction))
        }
    }

    fun refreshPermissions() {
        permissionManager.refresh()
    }

    private fun activeSystemInstruction(): String =
        userProfile.value?.systemInstruction?.takeIf { it.isNotBlank() }
            ?: appContext.getString(R.string.default_system_instruction)

    private fun activeModel(): String =
        userProfile.value?.preferredModel?.takeIf { it.isNotBlank() } ?: "gemini-4-hydrogen"

    private fun activeVoice(): String =
        userProfile.value?.preferredVoice?.takeIf { it.isNotBlank() } ?: "Bodi"

    // ---- COMPOSER ACTIONS ----

    fun updateComposerText(value: String) {
        _composer.value = _composer.value.copy(text = value)
    }

    fun dismissError() {
        _composer.value = _composer.value.copy(errorBanner = null)
    }

    fun dismissInfo() {
        _composer.value = _composer.value.copy(infoBanner = null)
    }

    fun selectConversation(conversationId: String) {
        _activeConversationId.value = conversationId
    }

    fun startNewConversation() {
        _activeConversationId.value = null
        _composer.value = _composer.value.copy(
            text = "",
            selectedImages = emptyList(),
            attachedDocument = null,
            streamingText = "",
            errorBanner = null
        )
    }

    fun renameConversation(id: String, newTitle: String) {
        viewModelScope.launch { repository.updateConversation(id, title = newTitle) }
    }

    fun toggleArchiveConversation(id: String, archived: Boolean) {
        viewModelScope.launch { repository.updateConversation(id, archived = archived) }
    }

    fun togglePinConversation(id: String, pinned: Boolean) {
        viewModelScope.launch { repository.updateConversation(id, pinned = pinned) }
    }

    fun deleteConversation(id: String) {
        viewModelScope.launch {
            repository.deleteConversation(id)
            if (_activeConversationId.value == id) _activeConversationId.value = null
        }
    }

    fun updateSearchQuery(q: String) {
        _composer.value = _composer.value.copy(searchQuery = q)
    }

    fun toggleShowArchived(show: Boolean) {
        _composer.value = _composer.value.copy(showArchived = show)
    }

    fun attachImageUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                appContext.contentResolver.openInputStream(uri)?.use { stream ->
                    val raw = BitmapFactory.decodeStream(stream) ?: return@use
                    val scaled = scaleBitmap(raw, 1024)
                    _composer.value = _composer.value.copy(
                        selectedImages = (_composer.value.selectedImages + scaled).take(4)
                    )
                }
            }.onFailure { e ->
                _composer.value = _composer.value.copy(errorBanner = "Could not load image: ${e.message}")
            }
        }
    }

    fun attachBitmap(bitmap: Bitmap) {
        val scaled = scaleBitmap(bitmap, 1024)
        _composer.value = _composer.value.copy(
            selectedImages = (_composer.value.selectedImages + scaled).take(4)
        )
    }

    fun removeImageAt(index: Int) {
        val list = _composer.value.selectedImages.toMutableList()
        if (index in list.indices) {
            list.removeAt(index)
            _composer.value = _composer.value.copy(selectedImages = list)
        }
    }

    fun attachDocumentUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val cr = appContext.contentResolver
                val mime = cr.getType(uri) ?: "application/octet-stream"
                var name = "document"
                cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) name = c.getString(0) ?: name
                }
                val bytes = cr.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching
                if (bytes.size > 15 * 1024 * 1024) {
                    _composer.value = _composer.value.copy(errorBanner = "Attachment exceeds 15 MB limit.")
                    return@runCatching
                }
                val textPreview = if (mime.startsWith("text/") || name.endsWith(".md") || name.endsWith(".json") || name.endsWith(".csv")) {
                    bytes.toString(Charsets.UTF_8)
                } else null
                val doc = AttachedDocument(name, mime, bytes, textPreview)
                lastDocumentRef = doc
                _composer.value = _composer.value.copy(attachedDocument = doc)
            }.onFailure { e ->
                _composer.value = _composer.value.copy(errorBanner = "Failed to attach file: ${e.message}")
            }
        }
    }

    fun clearAttachment() {
        _composer.value = _composer.value.copy(attachedDocument = null)
    }

    fun toggleVoiceRecording() {
        if (_composer.value.isRecordingVoice) {
            val wav = audioEngine.stopSingleShotAndBuildWav()
            _composer.value = _composer.value.copy(isRecordingVoice = false)
            if (wav != null) {
                sendMessageInternal(overrideText = _composer.value.text, audioWavBytes = wav)
            }
        } else {
            val started = audioEngine.startSingleShotRecording(viewModelScope)
            if (started) {
                _composer.value = _composer.value.copy(isRecordingVoice = true, errorBanner = null)
            } else {
                _composer.value = _composer.value.copy(errorBanner = "Microphone permission required to record voice.")
            }
        }
    }

    fun stopGeneration() {
        activeGenerationJob?.cancel()
        activeGenerationJob = null
        _composer.value = _composer.value.copy(
            isGenerating = false,
            streamingText = "",
            activeToolStatus = null
        )
        DiagnosticsManager.setConnectionState(ConnectionState.DISCONNECTED)
    }

    fun sendMessage(quickPrompt: String? = null) {
        val text = quickPrompt ?: _composer.value.text
        sendMessageInternal(overrideText = text, audioWavBytes = null)
    }

    private fun sendMessageInternal(overrideText: String, audioWavBytes: ByteArray?) {
        val current = _composer.value
        val text = overrideText.trim()
        val images = current.selectedImages
        val doc = current.attachedDocument
        if (text.isBlank() && images.isEmpty() && doc == null && audioWavBytes == null) return
        if (current.isGenerating) return

        _composer.value = current.copy(
            text = "",
            selectedImages = emptyList(),
            attachedDocument = null,
            isGenerating = true,
            streamingText = "",
            activeToolStatus = null,
            errorBanner = null
        )

        activeGenerationJob = viewModelScope.launch {
            DiagnosticsManager.setConnectionState(ConnectionState.PROCESSING)
            try {
                val convId = _activeConversationId.value ?: run {
                    val title = text.take(48).ifBlank {
                        when {
                            audioWavBytes != null -> "Voice Message"
                            images.isNotEmpty() -> "Image Analysis"
                            else -> doc?.fileName ?: "New Chat"
                        }
                    }
                    val created = repository.createConversation(title = title, modelUsed = activeModel())
                    val newId = created.getOrThrow()
                    _activeConversationId.value = newId
                    newId
                }

                val modality = when {
                    audioWavBytes != null -> MessageModality.AUDIO
                    images.isNotEmpty() -> MessageModality.IMAGE
                    doc != null -> MessageModality.DOCUMENT
                    else -> MessageModality.TEXT
                }

                val existingMessages = (messagesState.value as? UiState.Success)?.data.orEmpty()
                val historyContents: List<Content> = existingMessages.takeLast(20).mapNotNull { m ->
                    if (m.role != "user" && m.role != "model") return@mapNotNull null
                    if (m.text.isBlank()) return@mapNotNull null
                    content(role = m.role) { text(m.text) }
                }

                val displayUserText = buildString {
                    if (text.isNotBlank()) append(text)
                    else if (audioWavBytes != null) append("🎤 Voice message")
                    else if (images.isNotEmpty()) append("Analyze attached image(s)")
                    if (doc != null) {
                        if (isNotEmpty()) append("\n")
                        append("📎 ${doc.fileName}")
                    }
                }
                repository.addMessage(convId, "user", displayUserText, modality)

                val memText = memories.value.take(15).joinToString("\n") { "- ${it.key}: ${it.content}" }
                val groundingOn = userProfile.value?.groundingEnabled ?: true
                val modelSelected = activeModel()

                val reply = aiEngine.sendMultimodalTurn(
                    conversationId = convId,
                    history = historyContents,
                    userText = text,
                    images = images,
                    audioWavBytes = audioWavBytes,
                    document = doc,
                    requestedModel = modelSelected,
                    groundingEnabled = groundingOn,
                    systemInstruction = activeSystemInstruction(),
                    memoryContext = memText,
                    disabledTools = localSettings.value.disabledTools,
                    onPartialText = { partial ->
                        _composer.value = _composer.value.copy(streamingText = partial)
                    },
                    onToolStarted = { toolName ->
                        DiagnosticsManager.setConnectionState(ConnectionState.EXECUTING_TOOL)
                        _composer.value = _composer.value.copy(activeToolStatus = toolName)
                    }
                )

                repository.addMessage(
                    conversationId = convId,
                    role = "model",
                    text = reply.text,
                    modality = MessageModality.TEXT,
                    modelName = reply.modelUsed,
                    latencyMs = reply.latencyMs,
                    toolCallName = reply.executedTools.firstOrNull(),
                    sources = reply.sources
                )

                _composer.value = _composer.value.copy(
                    isGenerating = false,
                    streamingText = "",
                    activeToolStatus = null
                )
                DiagnosticsManager.setConnectionState(ConnectionState.DISCONNECTED)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.localizedMessage ?: "Failed to generate response."
                DiagnosticsManager.log("ERROR", "Chat", msg)
                DiagnosticsManager.setConnectionState(ConnectionState.ERROR)
                _composer.value = _composer.value.copy(
                    isGenerating = false,
                    streamingText = "",
                    activeToolStatus = null,
                    errorBanner = msg
                )
            }
        }
    }

    // ---- LIVE CONVERSATION ----

    fun openLiveConversation() {
        _isLiveScreenOpen.value = true
        val convId = _activeConversationId.value
        val s = localSettings.value
        LiveSessionService.start(appContext, withCamera = _isCameraPreviewEnabled.value, withProjection = screenEngine.isSharing.value)
        liveSessionManager.startSession(
            scope = viewModelScope,
            conversationId = convId,
            voiceName = activeVoice(),
            systemInstruction = activeSystemInstruction(),
            disabledTools = s.disabledTools,
            echoCancellation = s.echoCancellation,
            noiseSuppression = s.noiseSuppression,
            onTranscriptFinalized = { userText, modelText ->
                viewModelScope.launch {
                    val targetConv = _activeConversationId.value ?: repository.createConversation(
                        title = userText.take(40).ifBlank { "Live Voice Session" },
                        modelUsed = "gemini-4-live"
                    ).getOrNull()?.also { _activeConversationId.value = it }
                    if (targetConv != null) {
                        if (userText.isNotBlank()) repository.addMessage(targetConv, "user", userText, MessageModality.LIVE, "gemini-4-live")
                        if (modelText.isNotBlank()) repository.addMessage(targetConv, "model", modelText, MessageModality.LIVE, "gemini-4-live")
                    }
                }
            }
        )
    }

    fun minimizeLiveConversation() {
        _isLiveScreenOpen.value = false
    }

    fun endLiveConversation() {
        liveSessionManager.stopSession()
        screenEngine.stop()
        cameraEngine.clear()
        _isCameraPreviewEnabled.value = false
        _isLiveScreenOpen.value = false
        LiveSessionService.stop(appContext)
    }

    fun toggleLiveCamera() {
        _isCameraPreviewEnabled.value = !_isCameraPreviewEnabled.value
        if (!_isCameraPreviewEnabled.value) cameraEngine.clear()
    }

    fun toggleLiveCaptions() {
        _isCaptionsEnabled.value = !_isCaptionsEnabled.value
    }

    fun onLiveCameraFrame(bitmap: Bitmap, rotation: Int) {
        val s = localSettings.value
        cameraEngine.submitFrame(
            bitmap = bitmap,
            rotationDegrees = rotation,
            fps = s.cameraFps,
            jpegQuality = s.jpegQuality
        ) { _, scaled ->
            liveSessionManager.sendVisualFrame(viewModelScope, scaled, s.jpegQuality)
        }
    }

    fun startScreenShare(resultCode: Int, data: Intent) {
        val s = localSettings.value
        LiveSessionService.start(appContext, withCamera = _isCameraPreviewEnabled.value, withProjection = true)
        screenEngine.start(
            resultCode = resultCode,
            resultData = data,
            fps = s.screenShareFps,
            jpegQuality = s.jpegQuality
        ) { _, frame ->
            liveSessionManager.sendVisualFrame(viewModelScope, frame, s.jpegQuality)
        }
    }

    fun stopScreenShare() {
        screenEngine.stop()
    }

    // ---- SETTINGS / MEMORY / NOTES / REMINDERS ----

    fun updatePreferredModel(modelId: String) {
        viewModelScope.launch { repository.updateUserProfile(preferredModel = modelId) }
    }

    fun updatePreferredVoice(voiceId: String) {
        viewModelScope.launch { repository.updateUserProfile(preferredVoice = voiceId) }
    }

    fun updateSystemInstruction(instruction: String) {
        viewModelScope.launch {
            repository.updateUserProfile(systemInstruction = instruction)
            _composer.value = _composer.value.copy(infoBanner = "System instruction saved.")
        }
    }

    fun updateThemeMode(mode: ThemeMode) {
        viewModelScope.launch { repository.updateUserProfile(themeMode = mode) }
    }

    fun updateGroundingEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.updateUserProfile(groundingEnabled = enabled) }
    }

    fun updateLiveCaptionsPref(enabled: Boolean) {
        _isCaptionsEnabled.value = enabled
        viewModelScope.launch { repository.updateUserProfile(liveCaptionsEnabled = enabled) }
    }

    fun updateLocalSettings(transform: (LocalDeviceSettings) -> LocalDeviceSettings) {
        viewModelScope.launch { settingsStore.update(transform) }
    }

    fun toggleToolEnabled(toolName: String, enabled: Boolean) {
        updateLocalSettings { s ->
            val next = if (enabled) s.disabledTools - toolName else s.disabledTools + toolName
            s.copy(disabledTools = next)
        }
    }

    fun setFloatingOrb(enabled: Boolean) {
        updateLocalSettings { it.copy(floatingOrbEnabled = enabled) }
        if (enabled) FloatingOrbService.start(appContext) else FloatingOrbService.stop(appContext)
    }

    fun runConnectionTest() {
        viewModelScope.launch {
            _composer.value = _composer.value.copy(connectionTestResult = "Testing connection…")
            val (_, msg) = aiEngine.testConnection()
            _composer.value = _composer.value.copy(connectionTestResult = msg)
        }
    }

    fun addMemory(key: String, content: String, category: MemoryCategory) {
        viewModelScope.launch { repository.saveMemory(key, content, category) }
    }

    fun deleteMemory(id: String) {
        viewModelScope.launch { repository.deleteMemory(id) }
    }

    fun addNote(title: String, content: String) {
        viewModelScope.launch { repository.createNote(title, content) }
    }

    fun deleteNote(id: String) {
        viewModelScope.launch { repository.deleteNote(id) }
    }

    fun addReminder(title: String, dueTime: String?) {
        viewModelScope.launch { repository.createReminder(title, dueTimeText = dueTime) }
    }

    fun toggleReminder(id: String, completed: Boolean) {
        viewModelScope.launch { repository.toggleReminder(id, completed) }
    }

    fun deleteReminder(id: String) {
        viewModelScope.launch { repository.deleteReminder(id) }
    }

    fun exportConversationMarkdown(): String = buildString {
        val convId = _activeConversationId.value
        val convTitle = (conversationsState.value as? UiState.Success)?.data
            ?.firstOrNull { it.id == convId }?.title ?: "Nova Live Conversation"
        appendLine("# $convTitle")
        appendLine()
        val msgs = (messagesState.value as? UiState.Success)?.data.orEmpty()
        msgs.forEach { m ->
            appendLine("**${m.role.uppercase()}** (${m.modality}):")
            appendLine(m.text)
            appendLine()
        }
    }

    fun cleanupOnSignOut() {
        orchestrator.emergencyStop()
        stopGeneration()
        endLiveConversation()
        FloatingOrbService.stop(appContext)
    }

    override fun onCleared() {
        FloatingOrbService.onEmergencyStopCallback = null
        taskManager.cancelAllActive()
        liveSessionManager.stopSession()
        screenEngine.stop()
        audioEngine.releaseAll()
        super.onCleared()
    }

    private fun scaleBitmap(src: Bitmap, maxDim: Int): Bitmap {
        val maxSide = maxOf(src.width, src.height)
        if (maxSide <= maxDim) return src
        val ratio = maxDim.toFloat() / maxSide.toFloat()
        return Bitmap.createScaledBitmap(
            src,
            (src.width * ratio).toInt().coerceAtLeast(1),
            (src.height * ratio).toInt().coerceAtLeast(1),
            true
        )
    }

    private fun findFirestoreError(error: Throwable): FirebaseFirestoreException? =
        generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()

    private fun isPureCancellation(error: Throwable): Boolean =
        findFirestoreError(error) == null && error is CancellationException
}
