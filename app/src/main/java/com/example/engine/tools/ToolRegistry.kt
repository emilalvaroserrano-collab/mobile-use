package com.example.engine.tools

import com.example.core.database.NovaRepository
import com.example.core.diagnostics.DiagnosticsManager
import com.google.firebase.ai.type.FunctionDeclaration
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.Tool
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

typealias ToolHandler = suspend (args: Map<String, Any?>) -> Pair<Boolean, Map<String, Any?>>

class ToolRegistry(
    private val repository: NovaRepository,
) {
    private val definitions = linkedMapOf<String, ToolDefinition>()
    private val handlers = linkedMapOf<String, ToolHandler>()

    fun register(definition: ToolDefinition, handler: ToolHandler) {
        definitions[definition.name] = definition
        handlers[definition.name] = handler
    }

    fun allDefinitions(): List<ToolDefinition> = definitions.values.toList()

    fun enabledDeclarations(disabledTools: Set<String>): List<FunctionDeclaration> =
        definitions.values
            .filter { it.name !in disabledTools }
            .map { it.toFunctionDeclaration() }

    fun toFirebaseTool(disabledTools: Set<String>): Tool? {
        val decls = enabledDeclarations(disabledTools)
        return if (decls.isEmpty()) null else Tool.functionDeclarations(decls)
    }

    suspend fun execute(
        toolName: String,
        args: Map<String, Any?>,
        conversationId: String?,
        disabledTools: Set<String>,
        timeoutMs: Long = 15_000L,
    ): ToolExecutionResult {
        val start = System.currentTimeMillis()
        DiagnosticsManager.incrementToolCall()

        if (toolName in disabledTools) {
            val dur = System.currentTimeMillis() - start
            val res = ToolExecutionResult(
                toolName = toolName,
                success = false,
                data = mapOf("error" to "Tool '$toolName' is disabled in Settings."),
                summary = "Disabled",
                durationMs = dur
            )
            logSafely(conversationId, toolName, args, res)
            return res
        }

        val handler = handlers[toolName]
        if (handler == null) {
            val dur = System.currentTimeMillis() - start
            val res = ToolExecutionResult(
                toolName = toolName,
                success = false,
                data = mapOf("error" to "Unknown tool: $toolName"),
                summary = "Unknown tool",
                durationMs = dur
            )
            logSafely(conversationId, toolName, args, res)
            return res
        }

        return try {
            val (ok, data) = withTimeout(timeoutMs) { handler(args) }
            val dur = System.currentTimeMillis() - start
            val summary = data["summary"]?.toString()
                ?: if (ok) "Completed" else (data["error"]?.toString() ?: "Failed")
            val result = ToolExecutionResult(
                toolName = toolName,
                success = ok,
                data = data,
                summary = summary,
                durationMs = dur
            )
            DiagnosticsManager.log(if (ok) "INFO" else "WARN", "Tool:$toolName", summary)
            logSafely(conversationId, toolName, args, result)
            result
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val dur = System.currentTimeMillis() - start
            val msg = e.localizedMessage ?: "Tool execution failed"
            DiagnosticsManager.log("ERROR", "Tool:$toolName", msg)
            val result = ToolExecutionResult(
                toolName = toolName,
                success = false,
                data = mapOf("error" to msg),
                summary = msg,
                durationMs = dur
            )
            logSafely(conversationId, toolName, args, result)
            result
        }
    }

    private suspend fun logSafely(
        conversationId: String?,
        toolName: String,
        args: Map<String, Any?>,
        result: ToolExecutionResult,
    ) {
        val safeArgs = com.example.core.security.SensitiveDataRedactor.redactMap(args)
        val safeData = com.example.core.security.SensitiveDataRedactor.redactMap(result.data)
        val argsJson = runCatching { JSONObject(safeArgs).toString() }.getOrDefault("{}")
        val resJson = runCatching { JSONObject(safeData).toString() }.getOrDefault(
            com.example.core.security.SensitiveDataRedactor.redactText(result.summary)
        )
        repository.logToolExecution(
            conversationId = conversationId,
            toolName = toolName,
            argumentsText = argsJson,
            resultText = resJson,
            status = if (result.success) "SUCCESS" else "ERROR",
            durationMs = result.durationMs
        )
    }

    companion object {
        fun stringParam(desc: String) = Schema.string(description = desc)
        fun intParam(desc: String) = Schema.integer(description = desc)
        fun boolParam(desc: String) = Schema.boolean(description = desc)
    }
}
