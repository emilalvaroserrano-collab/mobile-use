package com.example.providers

enum class ProviderType(
    val label: String,
    val defaultEndpoint: String,
    val defaultModel: String,
    val requiresApiKey: Boolean,
    val supportsVision: Boolean,
    val supportsTools: Boolean,
    val isBuiltIn: Boolean = false,
) {
    GEMINI_FIREBASE(
        label = "Google Gemini (Built-in)",
        defaultEndpoint = "firebase-ai-logic",
        defaultModel = "gemini-4-hydrogen",
        requiresApiKey = false,
        supportsVision = true,
        supportsTools = true,
        isBuiltIn = true
    ),
    OPENAI(
        label = "OpenAI",
        defaultEndpoint = "https://api.openai.com/v1",
        defaultModel = "gpt-4.1-mini",
        requiresApiKey = true,
        supportsVision = true,
        supportsTools = true
    ),
    ANTHROPIC(
        label = "Anthropic Claude",
        defaultEndpoint = "https://api.anthropic.com/v1",
        defaultModel = "claude-sonnet-4-20250514",
        requiresApiKey = true,
        supportsVision = true,
        supportsTools = true
    ),
    OPENROUTER(
        label = "OpenRouter",
        defaultEndpoint = "https://openrouter.ai/api/v1",
        defaultModel = "openai/gpt-4.1-mini",
        requiresApiKey = true,
        supportsVision = true,
        supportsTools = true
    ),
    GROQ(
        label = "Groq",
        defaultEndpoint = "https://api.groq.com/openai/v1",
        defaultModel = "llama-3.3-70b-versatile",
        requiresApiKey = true,
        supportsVision = false,
        supportsTools = true
    ),
    DEEPSEEK(
        label = "DeepSeek",
        defaultEndpoint = "https://api.deepseek.com/v1",
        defaultModel = "deepseek-chat",
        requiresApiKey = true,
        supportsVision = false,
        supportsTools = true
    ),
    MISTRAL(
        label = "Mistral",
        defaultEndpoint = "https://api.mistral.ai/v1",
        defaultModel = "mistral-small-latest",
        requiresApiKey = true,
        supportsVision = false,
        supportsTools = true
    ),
    TOGETHER(
        label = "Together AI",
        defaultEndpoint = "https://api.together.xyz/v1",
        defaultModel = "meta-llama/Llama-3.3-70B-Instruct-Turbo",
        requiresApiKey = true,
        supportsVision = false,
        supportsTools = true
    ),
    FIREWORKS(
        label = "Fireworks AI",
        defaultEndpoint = "https://api.fireworks.ai/inference/v1",
        defaultModel = "accounts/fireworks/models/llama-v3p3-70b-instruct",
        requiresApiKey = true,
        supportsVision = false,
        supportsTools = true
    ),
    HUGGINGFACE(
        label = "Hugging Face Router",
        defaultEndpoint = "https://router.huggingface.co/v1",
        defaultModel = "Qwen/Qwen2.5-72B-Instruct",
        requiresApiKey = true,
        supportsVision = false,
        supportsTools = false
    ),
    OLLAMA(
        label = "Ollama / Self-Hosted (HTTPS)",
        defaultEndpoint = "https://your-ollama-host.example/v1",
        defaultModel = "llama3.2",
        requiresApiKey = false,
        supportsVision = false,
        supportsTools = false
    ),
    CUSTOM_OPENAI(
        label = "Custom OpenAI-Compatible",
        defaultEndpoint = "https://api.example.com/v1",
        defaultModel = "custom-model",
        requiresApiKey = true,
        supportsVision = false,
        supportsTools = true
    ),
}

enum class WorkerRole(
    val displayName: String,
    val description: String,
    val defaultModelId: String,
    val requiresVision: Boolean = false,
) {
    PLANNER("Planner", "Decomposes goals into ordered executable steps.", "gemini-4-hydrogen"),
    MOBILE_USE("Mobile-Use", "Drives Accessibility nodes, gestures, and UI navigation.", "gemini-3.5-flash-lite"),
    APP_USE("App-Use", "Uses intents, deep links, and app-specific workflows.", "gemini-3.5-flash-lite"),
    VISION("Vision", "Interprets screenshots, camera frames, and layouts.", "gemini-4-hydrogen", requiresVision = true),
    SYSTEM("System", "Queries device state, settings, and permissions.", "gemini-3.5-flash-lite"),
    RESEARCH("Research", "Performs grounded web lookup and fact synthesis.", "gemini-helium"),
    VERIFICATION("Verification", "Confirms outcomes after execution before reporting.", "gemini-3.5-flash-lite"),
}

data class ProviderCapabilityProfile(
    val supportsStreaming: Boolean,
    val supportsVision: Boolean,
    val supportsToolCalling: Boolean,
    val supportsJsonMode: Boolean,
    val maxContextTokens: Int,
)

data class ProviderConfig(
    val providerType: ProviderType,
    val enabled: Boolean = providerType.isBuiltIn,
    val endpointUrl: String = providerType.defaultEndpoint,
    val defaultModel: String = providerType.defaultModel,
    val temperature: Float = 0.3f,
    val maxOutputTokens: Int = 1024,
    val timeoutMs: Long = 20_000L,
    val maxRetries: Int = 1,
    val allowScreenContext: Boolean = providerType.isBuiltIn,
)

data class WorkerModelAssignment(
    val role: WorkerRole,
    val primaryProvider: ProviderType = ProviderType.GEMINI_FIREBASE,
    val primaryModel: String = role.defaultModelId,
    val fallbackProvider: ProviderType = ProviderType.GEMINI_FIREBASE,
    val fallbackModel: String = "gemini-3.5-flash-lite",
    val enabled: Boolean = true,
)

data class TokenUsage(
    val promptTokens: Int = 0,
    val completionTokens: Int = 0,
    val totalTokens: Int = 0,
)

data class ProviderResponse(
    val text: String,
    val providerType: ProviderType,
    val modelUsed: String,
    val latencyMs: Long,
    val tokenUsage: TokenUsage = TokenUsage(),
)

data class ProviderMetrics(
    val providerType: ProviderType,
    val requestCount: Long = 0L,
    val successCount: Long = 0L,
    val errorCount: Long = 0L,
    val lastLatencyMs: Long = 0L,
    val avgLatencyMs: Long = 0L,
    val totalTokens: Long = 0L,
    val lastError: String? = null,
    val lastHealthOk: Boolean? = null,
    val lastHealthMessage: String? = null,
)

data class ProviderRequest(
    val systemInstruction: String,
    val prompt: String,
    val model: String,
    val temperature: Float = 0.3f,
    val maxTokens: Int = 1024,
    val timeoutMs: Long = 20_000L,
    val expectJson: Boolean = false,
)

interface ModelProvider {
    val type: ProviderType
    val capabilities: ProviderCapabilityProfile
    suspend fun generateText(request: ProviderRequest, config: ProviderConfig, apiKey: String?): ProviderResponse
    suspend fun healthCheck(config: ProviderConfig, apiKey: String?): Pair<Boolean, String>
}
