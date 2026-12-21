package com.example.providers

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Unified adapter for OpenAI-compatible HTTPS endpoints (OpenAI, OpenRouter, Groq,
 * DeepSeek, Mistral, Together, Fireworks, Hugging Face, Ollama/self-hosted, custom).
 */
class OpenAiCompatibleProvider(
    override val type: ProviderType,
) : ModelProvider {
    override val capabilities = ProviderCapabilityProfile(
        supportsStreaming = true,
        supportsVision = type.supportsVision,
        supportsToolCalling = type.supportsTools,
        supportsJsonMode = true,
        maxContextTokens = 128_000
    )

    private val baseClient = OkHttpClient.Builder().build()

    override suspend fun generateText(
        request: ProviderRequest,
        config: ProviderConfig,
        apiKey: String?,
    ): ProviderResponse = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val endpoint = config.endpointUrl.trim().trimEnd('/')
        require(endpoint.startsWith("https://")) {
            "HTTPS endpoint URL is required for ${type.label}."
        }
        if (type.requiresApiKey && apiKey.isNullOrBlank()) {
            throw IllegalStateException("API key not configured for ${type.label}.")
        }

        val url = if (endpoint.endsWith("/chat/completions")) endpoint else "$endpoint/chat/completions"
        val model = request.model.ifBlank { config.defaultModel.ifBlank { type.defaultModel } }

        val messages = JSONArray().apply {
            if (request.systemInstruction.isNotBlank()) {
                put(JSONObject().apply {
                    put("role", "system")
                    put("content", request.systemInstruction)
                })
            }
            put(JSONObject().apply {
                put("role", "user")
                put("content", request.prompt)
            })
        }

        val payload = JSONObject().apply {
            put("model", model)
            put("messages", messages)
            put("temperature", request.temperature.toDouble().coerceIn(0.0, 2.0))
            put("max_tokens", request.maxTokens.coerceIn(32, 8192))
            if (request.expectJson) {
                put("response_format", JSONObject().put("type", "json_object"))
            }
        }

        val client = baseClient.newBuilder()
            .connectTimeout(request.timeoutMs.coerceIn(5_000L, 60_000L), TimeUnit.MILLISECONDS)
            .readTimeout(request.timeoutMs.coerceIn(5_000L, 60_000L), TimeUnit.MILLISECONDS)
            .build()

        val httpReq = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .header("Content-Type", "application/json")
            .apply {
                if (!apiKey.isNullOrBlank()) {
                    header("Authorization", "Bearer $apiKey")
                }
            }
            .build()

        client.newCall(httpReq).execute().use { resp ->
            val bodyStr = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("${type.label} HTTP ${resp.code}: ${bodyStr.take(240)}")
            }
            val json = JSONObject(bodyStr)
            val text = json.optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
                .orEmpty()
                .trim()
            val usageObj = json.optJSONObject("usage")
            val latency = System.currentTimeMillis() - start
            ProviderResponse(
                text = text,
                providerType = type,
                modelUsed = json.optString("model", model),
                latencyMs = latency,
                tokenUsage = TokenUsage(
                    promptTokens = usageObj?.optInt("prompt_tokens") ?: 0,
                    completionTokens = usageObj?.optInt("completion_tokens") ?: 0,
                    totalTokens = usageObj?.optInt("total_tokens") ?: 0
                )
            )
        }
    }

    override suspend fun healthCheck(config: ProviderConfig, apiKey: String?): Pair<Boolean, String> {
        return runCatching {
            val res = generateText(
                request = ProviderRequest(
                    systemInstruction = "",
                    prompt = "Reply with OK",
                    model = config.defaultModel,
                    maxTokens = 16,
                    timeoutMs = config.timeoutMs.coerceAtMost(15_000L)
                ),
                config = config,
                apiKey = apiKey
            )
            true to "Connected (${res.latencyMs}ms, model=${res.modelUsed})"
        }.getOrElse { e ->
            false to (e.localizedMessage ?: "Health check failed")
        }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
