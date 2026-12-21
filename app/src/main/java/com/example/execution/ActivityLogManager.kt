package com.example.execution

import com.example.core.database.ActivityLogEntity
import com.example.core.database.AgentOpsDao
import com.example.core.security.SensitiveDataRedactor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class ActivityLogItem(
    val id: String,
    val timestampMillis: Long,
    val timeLabel: String,
    val taskId: String?,
    val workerRole: String,
    val action: String,
    val target: String,
    val status: String,
    val details: String,
    val durationMs: Long,
)

/**
 * Redacted structured execution log feeding the Live Activity Feed, Developer Console,
 * and JSON / diagnostic report exports.
 */
class ActivityLogManager(
    private val dao: AgentOpsDao,
    private val scope: CoroutineScope,
) {
    private val fmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private val _logs = MutableStateFlow<List<ActivityLogItem>>(emptyList())
    val logs: StateFlow<List<ActivityLogItem>> = _logs.asStateFlow()

    init {
        scope.launch(Dispatchers.IO) {
            dao.observeLogs().collect { rows ->
                _logs.value = rows.map {
                    ActivityLogItem(
                        id = it.id,
                        timestampMillis = it.timestampMillis,
                        timeLabel = fmt.format(Date(it.timestampMillis)),
                        taskId = it.taskId,
                        workerRole = it.workerRole,
                        action = it.action,
                        target = it.target,
                        status = it.status,
                        details = it.redactedDetails,
                        durationMs = it.durationMs
                    )
                }
            }
        }
    }

    fun record(
        workerRole: String,
        action: String,
        target: String = "",
        status: String = "INFO",
        details: String = "",
        taskId: String? = null,
        durationMs: Long = 0L,
    ) {
        val now = System.currentTimeMillis()
        val safeDetails = SensitiveDataRedactor.redactText(details).take(400)
        val safeTarget = SensitiveDataRedactor.redactText(target).take(120)
        val entity = ActivityLogEntity(
            id = "log_${UUID.randomUUID().toString().take(10)}",
            timestampMillis = now,
            taskId = taskId,
            workerRole = workerRole,
            action = action,
            target = safeTarget,
            status = status,
            redactedDetails = safeDetails,
            durationMs = durationMs
        )
        val item = ActivityLogItem(
            id = entity.id,
            timestampMillis = now,
            timeLabel = fmt.format(Date(now)),
            taskId = taskId,
            workerRole = workerRole,
            action = action,
            target = safeTarget,
            status = status,
            details = safeDetails,
            durationMs = durationMs
        )
        _logs.value = (listOf(item) + _logs.value).take(200)
        scope.launch(Dispatchers.IO) {
            runCatching { dao.insertLog(entity) }
        }
    }

    fun exportAsJson(): String {
        val arr = JSONArray()
        _logs.value.forEach { item ->
            arr.put(JSONObject().apply {
                put("time", item.timeLabel)
                put("task_id", item.taskId ?: "")
                put("worker", item.workerRole)
                put("action", item.action)
                put("target", item.target)
                put("status", item.status)
                put("duration_ms", item.durationMs)
                put("details", item.details)
            })
        }
        return JSONObject()
            .put("exported_at", fmt.format(Date()))
            .put("count", _logs.value.size)
            .put("events", arr)
            .toString(2)
    }

    fun exportDiagnosticSummary(): String = buildString {
        appendLine("=== Nova Live Agent Activity Report ===")
        appendLine("Events: ${_logs.value.size}")
        appendLine()
        _logs.value.take(60).forEach { e ->
            appendLine("[${e.timeLabel}] ${e.status} | ${e.workerRole} | ${e.action} (${e.durationMs}ms) ${if (e.target.isNotBlank()) "-> ${e.target}" else ""}")
            if (e.details.isNotBlank()) appendLine("   ${e.details}")
        }
    }
}
