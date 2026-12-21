package com.example.core.common

enum class ConnectionState(val label: String) {
    DISCONNECTED("Ready"),
    CONNECTING("Connecting"),
    CONNECTED("Connected"),
    LISTENING("Listening"),
    PROCESSING("Thinking"),
    SPEAKING("Speaking"),
    EXECUTING_TOOL("Running Tool"),
    RECONNECTING("Reconnecting"),
    ERROR("Error"),
}

enum class MessageModality {
    TEXT, AUDIO, IMAGE, CAMERA, SCREEN, DOCUMENT, LIVE;

    companion object {
        fun fromRaw(raw: String?): MessageModality =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: TEXT
    }
}

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    DARK("Dark"),
    LIGHT("Light");

    companion object {
        fun fromRaw(raw: String?): ThemeMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: DARK
    }
}

enum class MemoryCategory(val label: String) {
    PREFERENCE("Preference"),
    FACT("Fact"),
    CONTEXT("Context"),
    TASK("Task"),
    GENERAL("General");

    companion object {
        fun fromRaw(raw: String?): MemoryCategory =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: GENERAL
    }
}

data class VoicePreset(
    val id: String,
    val displayName: String,
    val tone: String,
)

val SUPPORTED_VOICES = listOf(
    VoicePreset("Bodi", "Bodi", "Warm & natural"),
    VoicePreset("Puck", "Puck", "Upbeat & clear"),
    VoicePreset("Charon", "Charon", "Deep & calm"),
    VoicePreset("Kore", "Kore", "Bright & articulate"),
    VoicePreset("Fenrir", "Fenrir", "Confident & crisp"),
    VoicePreset("Aoede", "Aoede", "Smooth & expressive"),
)

data class ModelOption(
    val id: String,
    val label: String,
    val badge: String,
    val description: String,
)

val SUPPORTED_CHAT_MODELS = listOf(
    ModelOption(
        id = "gemini-4-hydrogen",
        label = "Gemini 4 Hydrogen",
        badge = "Default",
        description = "Balanced intelligence & multimodal speed with LOW thinking."
    ),
    ModelOption(
        id = "gemini-3.5-flash-lite",
        label = "Gemini 3.5 Flash Lite",
        badge = "Low Latency",
        description = "Ultra-fast responses for quick interactive turns."
    ),
    ModelOption(
        id = "gemini-helium",
        label = "Gemini Helium",
        badge = "Search",
        description = "Real-time Google Search grounding & up-to-date answers."
    ),
    ModelOption(
        id = "gemini-4-live",
        label = "Gemini 4 Live",
        badge = "Live API",
        description = "Real-time bidirectional voice & multimodal streaming."
    ),
)

data class GroundingSource(
    val title: String,
    val url: String,
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
