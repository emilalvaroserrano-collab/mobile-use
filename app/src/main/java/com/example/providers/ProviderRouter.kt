package com.example.providers

import com.example.core.diagnostics.DiagnosticsManager
import com.example.core.security.SensitiveDataRedactor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Capability-aware AI provider router selecting primary and fallback providers per worker role,
 * enforcing screen-context privacy permissions, redacting sensitive content for 3P providers,
 * and recording real latency/token/success metrics.
 */
class ProviderRouter(
    val configStore: ProviderConfigStore,
) {
    private val providers: Map<ProviderType, ModelProvider> = buildMap {
        put(ProviderType.GEMINI_FIREBASE, FirebaseGeminiProvider())
        put(ProviderType.ANTHROPIC, AnthropicProvider())
        ProviderType.entries
            .filter { it != ProviderType.GEMINI_FIREBASE && it != ProviderType.ANTHROPIC }
            .forEach { put(it, OpenAiCompatibleProvider(it)) }
    }

    private val _metrics = MutableStateFlow(
        ProviderType.entries.associateWith { ProviderMetrics(it) }
    )
    val metrics: StateFlow<Map<ProviderType, ProviderMetrics>> = _metrics.asStateFlow()

    suspend fun routeForWorker(
        role: WorkerRole,
        systemInstruction: String,
        prompt: String,
        includesScreenContext: Boolean = false,
        expectJson: Boolean = false,
    ): ProviderResponse {
        val assignment = configStore.assignments.value[role] ?: WorkerModelAssignment(role)
        val candidates = buildList {
            add(assignment.primaryProvider to assignment.primaryModel)
            if (assignment.fallbackProvider != assignment.primaryProvider ||
                assignment.fallbackModel != assignment.primaryModel
            ) {
                add(assignment.fallbackProvider to assignment.fallbackModel)
            }
            if (none { it.first == ProviderType.GEMINI_FIREBASE }) {
                add(ProviderType.GEMINI_FIREBASE to "gemini-3.5-flash-lite")
            }
        }

        var lastError: Exception? = null
        for ((type, modelId) in candidates) {
            val cfg = configStore.configs.value[type] ?: ProviderConfig(type)
            if (!cfg.enabled) continue
            if (includesScreenContext && !cfg.allowScreenContext && !type.isBuiltIn) continue
            if (type.requiresApiKey && !configStore.hasApiKey(type)) continue

            val provider = providers[type] ?: continue
            val sanitizedPrompt = if (type.isBuiltIn) prompt else SensitiveDataRedactor.redactText(prompt)
            val apiKey = if (type.isBuiltIn) null else configStore.getApiKey(type)

            val attempts = cfg.maxRetries.coerceIn(0, 2) + 1
            for (attempt in 1..attempts) {
                try {
                    recordStart(type)
                    val res = provider.generateText(
                        request = ProviderRequest(
                            systemInstruction = systemInstruction,
                            prompt = sanitizedPrompt,
                            model = modelId.ifBlank { cfg.defaultModel },
                            temperature = cfg.temperature,
                            maxTokens = cfg.maxOutputTokens,
                            timeoutMs = cfg.timeoutMs,
                            expectJson = expectJson
                        ),
                        config = cfg,
                        apiKey = apiKey
                    )
                    recordSuccess(type, res.latencyMs, res.tokenUsage.totalTokens.toLong())
                    return res
                } catch (e: Exception) {
                    lastError = e
                    recordError(type, e.localizedMessage ?: "Provider error")
                    DiagnosticsManager.log("WARN", "Provider:${type.name}", "Attempt $attempt failed: ${e.localizedMessage}")
                }
            }
        }

        throw lastError ?: IllegalStateException("No available AI provider configured for worker ${role.displayName}.")
    }

    suspend fun testProvider(type: ProviderType): Pair<Boolean, String> {
        val cfg = configStore.configs.value[type] ?: ProviderConfig(type)
        val provider = providers[type] ?: return false to "Provider adapter missing."
        val apiKey = if (type.isBuiltIn) null else configStore.getApiKey(type)
        val result = provider.healthCheck(cfg, apiKey)
        _metrics.update { map ->
            val curr = map[type] ?: ProviderMetrics(type)
            map + (type to curr.copy(lastHealthOk = result.first, lastHealthMessage = result.second))
        }
        return result
    }

    private fun recordStart(type: ProviderType) {
        _metrics.update { map ->
            val curr = map[type] ?: ProviderMetrics(type)
            map + (type to curr.copy(requestCount = curr.requestCount + 1))
        }
    }

    private fun recordSuccess(type: ProviderType, latencyMs: Long, tokens: Long) {
        _metrics.update { map ->
            val curr = map[type] ?: ProviderMetrics(type)
            val newSuccess = curr.successCount + 1
            val newAvg = ((curr.avgLatencyMs * curr.successCount) + latencyMs) / newSuccess
            map + (type to curr.copy(
                successCount = newSuccess,
                lastLatencyMs = latencyMs,
                avgLatencyMs = newAvg,
                totalTokens = curr.totalTokens + tokens,
                lastError = null
            ))
        }
    }

    private fun recordError(type: ProviderType, message: String) {
        _metrics.update { map ->
            val curr = map[type] ?: ProviderMetrics(type)
            map + (type to curr.copy(
                errorCount = curr.errorCount + 1,
                lastError = SensitiveDataRedactor.redactText(message).take(160)
            ))
        }
    }
}
