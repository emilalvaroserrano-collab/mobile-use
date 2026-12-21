package com.example.engine.tools

import com.google.firebase.ai.type.FunctionDeclaration
import com.google.firebase.ai.type.Schema

enum class ToolCategory(val label: String) {
    DEVICE("Device"),
    APPS("Apps"),
    PRODUCTIVITY("Productivity"),
    MEMORY("Memory"),
    WEB("Web & Vision"),
    SYSTEM("System"),
}

data class ToolDefinition(
    val name: String,
    val description: String,
    val category: ToolCategory,
    val parameters: Map<String, Schema> = emptyMap(),
    val optionalParameters: List<String> = emptyList(),
    val requiresConfirmation: Boolean = false,
) {
    fun toFunctionDeclaration(): FunctionDeclaration = FunctionDeclaration(
        name = name,
        description = description,
        parameters = parameters,
        optionalParameters = optionalParameters
    )
}

data class ToolExecutionResult(
    val toolName: String,
    val success: Boolean,
    val data: Map<String, Any?>,
    val summary: String,
    val durationMs: Long,
)
