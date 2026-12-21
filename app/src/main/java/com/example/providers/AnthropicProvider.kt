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

class AnthropicProvider : ModelProvider {
    override val type: ProviderType = ProviderType.ANTHROPIC
    override val capabilities = ProviderCapabilityProfile(
        supportsStreaming = true,
        supportsVision = true,
        supportsToolCalling = true,
        supportsJsonMode = false,
        maxContextTokens = 200_000
    )

    private val baseClient = OkHttpClient.Builder().build()

    override suspend fun generateText(
        request: ProviderRequest,
        config: ProviderConfig,
        apiKey: String?,
    ): ProviderResponse = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val endpoint = config.endpointUrl.trim().trimEnd('/')
        require(endpoint.startsWith("https://")) { "HTTPS endpoint required for Anthropic." }
        if (apiKey.isNullOrBlank()) throw IllegalStateException("Anthropic API key is not configured.")

        val url = if (endpoint.endsWith("/messages")) endpoint else "$endpoint/messages"
        val model = request.model.ifBlank { config.defaultModel.ifBlank { type.defaultModel } }

        val payload = JSONObject().apply {
            put("model", model)
            put("max_tokens", request.maxTokens.coerceIn(32, 8192))
            put("temperature", request.temperature.toDouble().coerceIn(0.0, 1.0))
            if (request.systemInstruction.isNotBlank()) put("system", request.systemInstruction)
            put("messages", JSONArray().put(JSONObject().apply {
                put("role", "user")
                put("content", request.prompt)
            }))
        }

        val client = baseClient.newBuilder()
            .connectTimeout(request.timeoutMs.coerceIn(5_000L, 60_000L), TimeUnit.MILLISECONDS)
            .readTimeout(request.timeoutMs.coerceIn(5_000L, 60_000L), TimeUnit.MILLISECONDS)
            .build()

        val httpReq = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .header("x-api-key", apiKey)
            .header("anthropic-version", "2023-06-01")
            .header("Content-Type", "application/json")
            .build()

        client.newCall(httpReq).execute().use { resp ->
            val bodyStr = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("Anthropic HTTP ${resp.code}: ${bodyStr.take(240)}")
            }
            val json = JSONObject(bodyStr)
            val contentArr = json.optJSONArray("content")
            val text = buildString {
                if (contentArr != null) {
                    for (i in 0 until contentArr.length()) {
                        val block = contentArr.optJSONObject(i)
                        if (block?.optString("type") == "text") {
                            append(block.optString("text"))
                        }
                    }
                }
            }.trim()
            val usage = json.optJSONObject("usage")
            val promptTok = usage?.optInt("input_tokens") ?: 0
            val compTok = usage?.optInt("output_tokens") ?: 0
            ProviderResponse(
                text = text,
                providerType = ProviderType.ANTHROPIC,
                modelUsed = json.optString("model", model),
                latencyMs = System.currentTimeMillis() - start,
                tokenUsage = TokenUsage(promptTok, compTok, promptTok + compTok)
            )
        }
    }

    override suspend fun healthCheck(config: ProviderConfig, apiKey: String?): Pair<Boolean, String> {
        return runCatching {
            val res = generateText(
                request = ProviderRequest("", "Reply with OK", config.defaultModel, maxTokens = 16, timeoutMs = 15_000L),
                config = config,
                apiKey = apiKey
            )
            true to "Connected (${res.latencyMs}ms)"
        }.getOrElse { e -> false to (e.localizedMessage ?: "Anthropic check failed") }
    }
}
