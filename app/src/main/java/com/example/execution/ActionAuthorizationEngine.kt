package com.example.execution

import com.example.core.security.SensitiveDataRedactor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

enum class RiskLevel(val label: String) {
    LOW("Routine"),
    MEDIUM("Needs Review"),
    HIGH("Requires Confirmation"),
}

data class PendingActionConfirmation(
    val id: String,
    val toolName: String,
    val targetApp: String,
    val riskLevel: RiskLevel,
    val reason: String,
    val redactedParams: String,
    val timestampMs: Long = System.currentTimeMillis(),
)

/**
 * Classifies actions by risk level and pauses consequential actions until the user
 * explicitly approves or denies them in the UI. Also owns the global Emergency Stop trigger.
 */
class ActionAuthorizationEngine {
    private val _pendingConfirmation = MutableStateFlow<PendingActionConfirmation?>(null)
    val pendingConfirmation: StateFlow<PendingActionConfirmation?> = _pendingConfirmation.asStateFlow()

    private val _emergencyStopActive = MutableStateFlow(false)
    val emergencyStopActive: StateFlow<Boolean> = _emergencyStopActive.asStateFlow()

    private var activeDeferred: CompletableDeferred<Boolean>? = null

    private val highRiskKeywords = listOf(
        "send_message", "send_email", "send_sms", "post", "publish",
        "purchase", "buy", "pay", "transfer", "checkout",
        "delete", "uninstall", "factory_reset", "wipe", "format",
        "privileged", "root"
    )

    fun classifyRisk(toolName: String, objectiveHint: String = ""): RiskLevel {
        val t = toolName.lowercase()
        val h = objectiveHint.lowercase()
        return when {
            highRiskKeywords.any { t.contains(it) } -> RiskLevel.HIGH
            t.contains("input_text") && (h.contains("send") || h.contains("delete") || h.contains("pay")) -> RiskLevel.HIGH
            t == "tap" && listOf("send", "delete", "buy", "pay", "confirm", "uninstall", "post", "remove").any { h.contains(it) } -> RiskLevel.HIGH
            t == "open_app_settings" || t == "write_settings" -> RiskLevel.MEDIUM
            else -> RiskLevel.LOW
        }
    }

    suspend fun requestApprovalIfNeeded(
        toolName: String,
        targetApp: String,
        params: Map<String, Any?>,
        objectiveHint: String = "",
    ): Boolean {
        if (_emergencyStopActive.value) return false
        val risk = classifyRisk(toolName, objectiveHint)
        if (risk == RiskLevel.LOW) return true

        val deferred = CompletableDeferred<Boolean>()
        activeDeferred = deferred
        val redacted = SensitiveDataRedactor.redactMap(params)
            .entries
            .joinToString(", ") { "${it.key}=${it.value}" }
            .take(240)

        _pendingConfirmation.value = PendingActionConfirmation(
            id = "confirm_${UUID.randomUUID().toString().take(8)}",
            toolName = toolName,
            targetApp = targetApp.ifBlank { "Android" },
            riskLevel = risk,
            reason = "Consequential action detected ($toolName). Confirm before Nova proceeds.",
            redactedParams = redacted
        )

        return try {
            deferred.await()
        } finally {
            if (activeDeferred === deferred) activeDeferred = null
            _pendingConfirmation.value = null
        }
    }

    fun approveCurrent() {
        activeDeferred?.complete(true)
    }

    fun denyCurrent() {
        activeDeferred?.complete(false)
    }

    fun triggerEmergencyStop() {
        _emergencyStopActive.value = true
        activeDeferred?.complete(false)
        _pendingConfirmation.value = null
    }

    fun clearEmergencyStop() {
        _emergencyStopActive.value = false
    }
}
