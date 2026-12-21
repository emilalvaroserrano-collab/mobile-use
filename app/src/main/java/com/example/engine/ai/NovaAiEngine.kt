package com.example.engine.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.core.common.GroundingSource
import com.example.core.diagnostics.DiagnosticsManager
import com.example.engine.tools.ToolRegistry
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.FunctionResponsePart
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.ByteArrayOutputStream

private const val TAG = "NovaAiEngine"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class AiReplyResult(
    val text: String,
    val modelUsed: String,
    val latencyMs: Long,
    val sources: List<GroundingSource> = emptyList(),
    val executedTools: List<String> = emptyList(),
)

data class AttachedDocument(
    val fileName: String,
    val mimeType: String,
    val bytes: ByteArray,
    val textPreview: String? = null,
)

class NovaAiEngine(
    private val toolRegistry: ToolRegistry,
) {
    private fun createModel(
        modelName: String,
        level: ThinkingLevel,
        systemInstructionText: String,
        tools: List<Tool>? = null,
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        },
        systemInstruction = if (systemInstructionText.isNotBlank()) {
            content { text(systemInstructionText) }
        } else null,
        tools = tools
    )

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        primaryModelName: String,
        block: suspend (GenerativeModel, String) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary, primaryModelName) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model $primaryModelName timed out; falling back to gemini-3.5-flash-lite", e)
            DiagnosticsManager.log("WARN", "AI", "Primary $primaryModelName timed out; failing over")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model $primaryModelName transient failure; failing over", e)
            DiagnosticsManager.log("WARN", "AI", "Primary transient error; failing over")
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback, "gemini-3.5-flash-lite") }
    }

    suspend fun searchWebGrounded(
        query: String,
        systemInstructionText: String = "",
    ): AiReplyResult {
        val start = System.currentTimeMillis()
        val searchModel = createModel(
            modelName = "gemini-helium",
            level = ThinkingLevel.LOW,
            systemInstructionText = systemInstructionText.ifBlank {
                "Answer using live Google Search results. Provide concise, factual, up-to-date information with clear differentiation between retrieved facts and reasoning."
            },
            tools = listOf(Tool.googleSearch())
        )
        val fallbackSearchModel = createModel(
            modelName = "gemini-3.5-flash-lite",
            level = ThinkingLevel.MINIMAL,
            systemInstructionText = systemInstructionText,
            tools = listOf(Tool.googleSearch())
        )

        return runWithFallback(searchModel, fallbackSearchModel, "gemini-helium") { model, usedModel ->
            val response = model.generateContent(query)
            val latency = System.currentTimeMillis() - start
            DiagnosticsManager.recordLatency(latency)
            val sources = extractSources(response.candidates.firstOrNull()?.groundingMetadata)
            val text = response.text?.trim().orEmpty().ifBlank { "No grounded summary returned." }
            AiReplyResult(
                text = text,
                modelUsed = usedModel,
                latencyMs = latency,
                sources = sources,
                executedTools = listOf("search_web")
            )
        }
    }

    suspend fun analyzeImage(bitmap: Bitmap, question: String): String {
        val primary = createModel("gemini-4-hydrogen", ThinkingLevel.LOW, "Describe images accurately and concisely.")
        val fallback = createModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, "Describe images accurately and concisely.")
        val prompt = content {
            image(bitmap)
            text(question)
        }
        return runWithFallback(primary, fallback, "gemini-4-hydrogen") { model, _ ->
            model.generateContent(prompt).text.orEmpty()
        }
    }

    suspend fun sendMultimodalTurn(
        conversationId: String?,
        history: List<Content>,
        userText: String,
        images: List<Bitmap>,
        audioWavBytes: ByteArray?,
        document: AttachedDocument?,
        requestedModel: String,
        groundingEnabled: Boolean,
        systemInstruction: String,
        memoryContext: String,
        disabledTools: Set<String>,
        onPartialText: (String) -> Unit,
        onToolStarted: (String) -> Unit,
    ): AiReplyResult {
        val start = System.currentTimeMillis()
        val effectiveSystem = buildString {
            append(systemInstruction)
            if (memoryContext.isNotBlank()) {
                append("\n\nPersistent User Memories:\n")
                append(memoryContext)
            }
        }

        val wantsSearch = groundingEnabled && requestedModel == "gemini-helium"
        val functionTool = toolRegistry.toFirebaseTool(disabledTools)
        val activeTools: List<Tool>? = when {
            wantsSearch -> listOf(Tool.googleSearch())
            functionTool != null -> listOf(functionTool)
            else -> null
        }

        val primaryModelName = when (requestedModel) {
            "gemini-3.5-flash-lite" -> "gemini-3.5-flash-lite"
            "gemini-helium" -> "gemini-helium"
            else -> "gemini-4-hydrogen"
        }
        val primaryLevel = if (primaryModelName == "gemini-3.5-flash-lite") {
            ThinkingLevel.MINIMAL
        } else {
            ThinkingLevel.LOW
        }

        val primaryModel = createModel(primaryModelName, primaryLevel, effectiveSystem, activeTools)
        val fallbackModel = createModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, effectiveSystem, activeTools)

        val userContent = content("user") {
            images.forEach { bmp ->
                image(bmp)
            }
            if (audioWavBytes != null && audioWavBytes.isNotEmpty()) {
                inlineData(audioWavBytes, "audio/wav")
            }
            if (document != null) {
                if (document.textPreview != null) {
                    text("Attached document '${document.fileName}':\n${document.textPreview.take(12000)}")
                } else {
                    inlineData(document.bytes, document.mimeType)
                    text("Attached file: ${document.fileName}")
                }
            }
            if (userText.isNotBlank()) {
                text(userText)
            } else if (audioWavBytes != null) {
                text("Listen to this voice message and respond naturally.")
            } else if (images.isNotEmpty()) {
                text("Analyze the attached image(s).")
            }
        }

        return runWithFallback(primaryModel, fallbackModel, primaryModelName) { model, usedModel ->
            val chat = model.startChat(history = history)
            val accumulated = StringBuilder()
            val sources = mutableListOf<GroundingSource>()
            val executedTools = mutableListOf<String>()

            // First streaming pass
            val pendingCalls = mutableListOf<com.google.firebase.ai.type.FunctionCallPart>()
            chat.sendMessageStream(userContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    onPartialText(accumulated.toString())
                }
                chunk.functionCalls.forEach { pendingCalls.add(it) }
                extractSources(chunk.candidates.firstOrNull()?.groundingMetadata).forEach { src ->
                    if (sources.none { it.url == src.url }) sources.add(src)
                }
            }

            // Tool execution loop (up to 3 chained steps)
            var currentCalls = pendingCalls.toList()
            var step = 0
            while (currentCalls.isNotEmpty() && step < 3) {
                step++
                val responseParts = currentCalls.map { call ->
                    onToolStarted(call.name)
                    executedTools.add(call.name)
                    val argsMap = call.args.mapValues { it.value.toString().trim('"') }
                    val res = toolRegistry.execute(
                        toolName = call.name,
                        args = argsMap,
                        conversationId = conversationId,
                        disabledTools = disabledTools
                    )
                    // Collect any grounding sources returned by search_web tool
                    @Suppress("UNCHECKED_CAST")
                    val toolSources = res.data["sources"] as? List<Map<String, String>>
                    toolSources?.forEach { m ->
                        val u = m["url"] ?: return@forEach
                        val t = m["title"] ?: u
                        if (sources.none { it.url == u }) sources.add(GroundingSource(t, u))
                    }
                    FunctionResponsePart(
                        name = call.name,
                        response = kotlinx.serialization.json.buildJsonObject {
                            put("ok", kotlinx.serialization.json.JsonPrimitive(res.success))
                            put("summary", kotlinx.serialization.json.JsonPrimitive(res.summary))
                            put("data", kotlinx.serialization.json.JsonPrimitive(runCatching { JSONObject(res.data).toString() }.getOrDefault(res.summary)))
                        }
                    )
                }
                val toolResponseContent = Content(role = "function", parts = responseParts)
                val nextCalls = mutableListOf<com.google.firebase.ai.type.FunctionCallPart>()
                chat.sendMessageStream(toolResponseContent).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        accumulated.append(delta)
                        onPartialText(accumulated.toString())
                    }
                    chunk.functionCalls.forEach { nextCalls.add(it) }
                    extractSources(chunk.candidates.firstOrNull()?.groundingMetadata).forEach { src ->
                        if (sources.none { it.url == src.url }) sources.add(src)
                    }
                }
                currentCalls = nextCalls
            }

            val latency = System.currentTimeMillis() - start
            DiagnosticsManager.recordLatency(latency)
            val finalText = accumulated.toString().trim()
            if (finalText.isBlank()) {
                throw IllegalStateException("Model returned an empty response.")
            }
            AiReplyResult(
                text = finalText,
                modelUsed = usedModel,
                latencyMs = latency,
                sources = sources,
                executedTools = executedTools
            )
        }
    }

    suspend fun testConnection(): Pair<Boolean, String> {
        return try {
            val start = System.currentTimeMillis()
            val model = createModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, "")
            val resp = withTimeout(15_000L) { model.generateContent("Reply with exactly: OK") }
            val ms = System.currentTimeMillis() - start
            DiagnosticsManager.recordLatency(ms)
            true to "Connected (${ms} ms) — ${resp.text?.trim().orEmpty()}"
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            DiagnosticsManager.log("ERROR", "ConnTest", e.localizedMessage ?: "Failed")
            false to (e.localizedMessage ?: "Connection test failed")
        }
    }

    private fun extractSources(metadata: com.google.firebase.ai.type.GroundingMetadata?): List<GroundingSource> {
        if (metadata == null) return emptyList()
        return metadata.groundingChunks.mapNotNull { chunk ->
            val web = chunk.web ?: return@mapNotNull null
            val uri = web.uri?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val title = web.title?.takeIf { it.isNotBlank() } ?: uri
            GroundingSource(title = title, url = uri)
        }
    }

    companion object {
        fun bitmapToJpegBytes(bitmap: Bitmap, quality: Int = 80): ByteArray {
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            return out.toByteArray()
        }
    }
}
