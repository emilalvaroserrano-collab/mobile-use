package com.example.providers

import android.content.Context
import com.example.core.security.SecureCredentialStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/**
 * Persists non-secret provider metadata and worker routing assignments locally.
 * API keys are NEVER stored here; they are delegated strictly to SecureCredentialStore (Android Keystore).
 */
class ProviderConfigStore(
    context: Context,
    val credentials: SecureCredentialStore,
) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _configs = MutableStateFlow(loadConfigs())
    val configs: StateFlow<Map<ProviderType, ProviderConfig>> = _configs.asStateFlow()

    private val _assignments = MutableStateFlow(loadAssignments())
    val assignments: StateFlow<Map<WorkerRole, WorkerModelAssignment>> = _assignments.asStateFlow()

    fun updateProviderConfig(config: ProviderConfig) {
        val next = _configs.value.toMutableMap()
        next[config.providerType] = config
        _configs.value = next
        saveConfigs(next)
    }

    fun updateWorkerAssignment(assignment: WorkerModelAssignment) {
        val next = _assignments.value.toMutableMap()
        next[assignment.role] = assignment
        _assignments.value = next
        saveAssignments(next)
    }

    fun saveApiKey(providerType: ProviderType, apiKey: String): Boolean {
        val ok = credentials.saveApiKey(providerType.name, apiKey)
        // Re-emit config snapshot so UI reflects updated key state
        _configs.value = _configs.value.toMap()
        return ok
    }

    fun getApiKey(providerType: ProviderType): String? = credentials.getApiKey(providerType.name)

    fun hasApiKey(providerType: ProviderType): Boolean =
        !providerType.requiresApiKey || credentials.hasApiKey(providerType.name)

    fun maskedKey(providerType: ProviderType): String =
        if (!providerType.requiresApiKey) "Managed by Firebase App Check"
        else credentials.maskedKeyPreview(providerType.name)

    private fun loadConfigs(): Map<ProviderType, ProviderConfig> {
        val raw = prefs.getString(KEY_CONFIGS, null) ?: return defaultConfigs()
        return runCatching {
            val obj = JSONObject(raw)
            ProviderType.entries.associateWith { type ->
                val item = obj.optJSONObject(type.name)
                if (item == null) {
                    ProviderConfig(type)
                } else {
                    ProviderConfig(
                        providerType = type,
                        enabled = if (type.isBuiltIn) true else item.optBoolean("enabled", false),
                        endpointUrl = item.optString("endpoint", type.defaultEndpoint).ifBlank { type.defaultEndpoint },
                        defaultModel = item.optString("model", type.defaultModel).ifBlank { type.defaultModel },
                        temperature = item.optDouble("temp", 0.3).toFloat(),
                        maxOutputTokens = item.optInt("maxTokens", 1024),
                        timeoutMs = item.optLong("timeoutMs", 20_000L),
                        maxRetries = item.optInt("retries", 1),
                        allowScreenContext = if (type.isBuiltIn) true else item.optBoolean("allowScreen", false)
                    )
                }
            }
        }.getOrElse { defaultConfigs() }
    }

    private fun saveConfigs(map: Map<ProviderType, ProviderConfig>) {
        val root = JSONObject()
        map.forEach { (type, cfg) ->
            root.put(type.name, JSONObject().apply {
                put("enabled", cfg.enabled)
                put("endpoint", cfg.endpointUrl)
                put("model", cfg.defaultModel)
                put("temp", cfg.temperature.toDouble())
                put("maxTokens", cfg.maxOutputTokens)
                put("timeoutMs", cfg.timeoutMs)
                put("retries", cfg.maxRetries)
                put("allowScreen", cfg.allowScreenContext)
            })
        }
        prefs.edit().putString(KEY_CONFIGS, root.toString()).apply()
    }

    private fun loadAssignments(): Map<WorkerRole, WorkerModelAssignment> {
        val raw = prefs.getString(KEY_ASSIGNMENTS, null) ?: return defaultAssignments()
        return runCatching {
            val obj = JSONObject(raw)
            WorkerRole.entries.associateWith { role ->
                val item = obj.optJSONObject(role.name)
                if (item == null) {
                    WorkerModelAssignment(role)
                } else {
                    val primary = runCatching { ProviderType.valueOf(item.optString("primary")) }
                        .getOrDefault(ProviderType.GEMINI_FIREBASE)
                    val fallback = runCatching { ProviderType.valueOf(item.optString("fallback")) }
                        .getOrDefault(ProviderType.GEMINI_FIREBASE)
                    WorkerModelAssignment(
                        role = role,
                        primaryProvider = primary,
                        primaryModel = item.optString("primaryModel", role.defaultModelId).ifBlank { role.defaultModelId },
                        fallbackProvider = fallback,
                        fallbackModel = item.optString("fallbackModel", "gemini-3.5-flash-lite").ifBlank { "gemini-3.5-flash-lite" },
                        enabled = item.optBoolean("enabled", true)
                    )
                }
            }
        }.getOrElse { defaultAssignments() }
    }

    private fun saveAssignments(map: Map<WorkerRole, WorkerModelAssignment>) {
        val root = JSONObject()
        map.forEach { (role, a) ->
            root.put(role.name, JSONObject().apply {
                put("primary", a.primaryProvider.name)
                put("primaryModel", a.primaryModel)
                put("fallback", a.fallbackProvider.name)
                put("fallbackModel", a.fallbackModel)
                put("enabled", a.enabled)
            })
        }
        prefs.edit().putString(KEY_ASSIGNMENTS, root.toString()).apply()
    }

    private fun defaultConfigs(): Map<ProviderType, ProviderConfig> =
        ProviderType.entries.associateWith { ProviderConfig(it) }

    private fun defaultAssignments(): Map<WorkerRole, WorkerModelAssignment> =
        WorkerRole.entries.associateWith { WorkerModelAssignment(it) }

    companion object {
        private const val PREFS_NAME = "nova_provider_configs"
        private const val KEY_CONFIGS = "provider_configs_json"
        private const val KEY_ASSIGNMENTS = "worker_assignments_json"
    }
}
