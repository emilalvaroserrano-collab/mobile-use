package com.example.providers

import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.withTimeout

class FirebaseGeminiProvider : ModelProvider {
    override val type: ProviderType = ProviderType.GEMINI_FIREBASE
    override val capabilities = ProviderCapabilityProfile(
        supportsStreaming = true,
        supportsVision = true,
        supportsToolCalling = true,
        supportsJsonMode = true,
        maxContextTokens = 1_000_000
    )

    override suspend fun generateText(
        request: ProviderRequest,
        config: ProviderConfig,
        apiKey: String?,
    ): ProviderResponse {
        val start = System.currentTimeMillis()
        val chosenModel = request.model.ifBlank { config.defaultModel.ifBlank { "gemini-3.5-flash-lite" } }
        val level = if (chosenModel == "gemini-3.5-flash-lite") ThinkingLevel.MINIMAL else ThinkingLevel.LOW
        val model = Firebase.ai.generativeModel(
            modelName = chosenModel,
            generationConfig = generationConfig {
                temperature = request.temperature.coerceIn(0f, 2f)
                maxOutputTokens = request.maxTokens.coerceIn(64, 8192)
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            },
            systemInstruction = if (request.systemInstruction.isNotBlank()) {
                content { text(request.systemInstruction) }
            } else null
        )
        val resp = withTimeout(request.timeoutMs.coerceIn(5_000L, 60_000L)) {
            model.generateContent(request.prompt)
        }
        val latency = System.currentTimeMillis() - start
        val usage = resp.usageMetadata
        return ProviderResponse(
            text = resp.text?.trim().orEmpty(),
            providerType = ProviderType.GEMINI_FIREBASE,
            modelUsed = chosenModel,
            latencyMs = latency,
            tokenUsage = TokenUsage(
                promptTokens = usage?.promptTokenCount ?: 0,
                completionTokens = usage?.candidatesTokenCount ?: 0,
                totalTokens = usage?.totalTokenCount ?: 0
            )
        )
    }

    override suspend fun healthCheck(config: ProviderConfig, apiKey: String?): Pair<Boolean, String> {
        return runCatching {
            val res = generateText(
                request = ProviderRequest(
                    systemInstruction = "",
                    prompt = "Reply with OK",
                    model = "gemini-3.5-flash-lite",
                    maxTokens = 16,
                    timeoutMs = 15_000L
                ),
                config = config,
                apiKey = null
            )
            true to "Connected (${res.latencyMs}ms)"
        }.getOrElse { e ->
            false to (e.localizedMessage ?: "Firebase AI Logic check failed")
        }
    }
}
