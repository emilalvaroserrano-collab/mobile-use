package com.example.execution

import com.example.core.database.AgentOpsDao
import com.example.core.database.AgentTaskEntity
import com.example.providers.WorkerRole
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

enum class AgentTaskStatus(val label: String) {
    QUEUED("Queued"),
    RUNNING("Running"),
    PAUSED("Paused"),
    AWAITING_CONFIRMATION("Awaiting Approval"),
    COMPLETED("Completed"),
    FAILED("Failed"),
    CANCELLED("Cancelled"),
}

enum class PipelineStage(val label: String) {
    IDLE("Idle"),
    OBSERVE("Observe"),
    UNDERSTAND("Understand"),
    PLAN("Plan"),
    SELECT_TOOL("Select Tool"),
    VALIDATE("Validate"),
    EXECUTE("Execute"),
    VERIFY("Verify"),
    COMPLETE("Complete"),
}

data class AgentTask(
    val taskId: String,
    val objective: String,
    val workerRole: WorkerRole,
    val status: AgentTaskStatus,
    val priority: Int = 1,
    val progressPercent: Int = 0,
    val currentStep: String = "Queued",
    val pipelineStage: PipelineStage = PipelineStage.IDLE,
    val resultSummary: String = "",
    val stepHistory: List<String> = emptyList(),
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
)

class WorkerCancellationToken {
    private val cancelled = AtomicBoolean(false)
    fun cancel() { cancelled.set(true) }
    fun isCancelled(): Boolean = cancelled.get()
}

/**
 * Coordinates background worker tasks with single-owner foreground UI mutex,
 * pause/resume/cancel lifecycle, Room persistence, and emergency stop support.
 */
class TaskManager(
    private val dao: AgentOpsDao,
    private val scope: CoroutineScope,
    private val activityLog: ActivityLogManager,
) {
    /** Guarantees only one worker drives Android UI/Accessibility at any moment. */
    val foregroundActionMutex = Mutex()

    private val _tasks = MutableStateFlow<List<AgentTask>>(emptyList())
    val tasks: StateFlow<List<AgentTask>> = _tasks.asStateFlow()

    private val _activePipelineStage = MutableStateFlow(PipelineStage.IDLE)
    val activePipelineStage: StateFlow<PipelineStage> = _activePipelineStage.asStateFlow()

    private val jobs = ConcurrentHashMap<String, Job>()
    private val tokens = ConcurrentHashMap<String, WorkerCancellationToken>()
    private val pausedFlags = ConcurrentHashMap<String, AtomicBoolean>()

    init {
        scope.launch(Dispatchers.IO) {
            dao.observeTasks().collect { rows ->
                if (_tasks.value.isEmpty() && rows.isNotEmpty()) {
                    _tasks.value = rows.map { row ->
                        AgentTask(
                            taskId = row.taskId,
                            objective = row.objective,
                            workerRole = runCatching { WorkerRole.valueOf(row.workerRole) }.getOrDefault(WorkerRole.PLANNER),
                            status = runCatching { AgentTaskStatus.valueOf(row.status) }.getOrDefault(AgentTaskStatus.COMPLETED),
                            priority = row.priority,
                            progressPercent = row.progressPercent,
                            currentStep = row.currentStep,
                            resultSummary = row.resultSummary,
                            createdAtMs = row.createdAtMillis,
                            updatedAtMs = row.updatedAtMillis
                        )
                    }
                }
            }
        }
    }

    fun createTask(objective: String, role: WorkerRole, priority: Int = 1): AgentTask {
        val task = AgentTask(
            taskId = "task_${UUID.randomUUID().toString().take(8)}",
            objective = objective.trim(),
            workerRole = role,
            status = AgentTaskStatus.QUEUED,
            priority = priority,
            currentStep = "Waiting for worker ${role.displayName}"
        )
        tokens[task.taskId] = WorkerCancellationToken()
        pausedFlags[task.taskId] = AtomicBoolean(false)
        upsert(task)
        activityLog.record(role.displayName, "task_created", task.taskId, "INFO", objective)
        return task
    }

    fun registerJob(taskId: String, job: Job) {
        jobs[taskId] = job
    }

    fun tokenFor(taskId: String): WorkerCancellationToken =
        tokens.getOrPut(taskId) { WorkerCancellationToken() }

    fun isPaused(taskId: String): Boolean = pausedFlags[taskId]?.get() == true

    fun updateTask(
        taskId: String,
        status: AgentTaskStatus? = null,
        progress: Int? = null,
        step: String? = null,
        stage: PipelineStage? = null,
        resultSummary: String? = null,
        appendHistory: String? = null,
    ): AgentTask? {
        var updated: AgentTask? = null
        _tasks.value = _tasks.value.map { t ->
            if (t.taskId != taskId) t
            else {
                val next = t.copy(
                    status = status ?: t.status,
                    progressPercent = (progress ?: t.progressPercent).coerceIn(0, 100),
                    currentStep = step ?: t.currentStep,
                    pipelineStage = stage ?: t.pipelineStage,
                    resultSummary = resultSummary ?: t.resultSummary,
                    stepHistory = if (appendHistory != null) (t.stepHistory + appendHistory).takeLast(25) else t.stepHistory,
                    updatedAtMs = System.currentTimeMillis()
                )
                updated = next
                next
            }
        }
        updated?.let { task ->
            if (stage != null) _activePipelineStage.value = stage
            persistAsync(task)
        }
        return updated
    }

    fun pauseTask(taskId: String): Boolean {
        val flag = pausedFlags[taskId] ?: return false
        flag.set(true)
        updateTask(taskId, status = AgentTaskStatus.PAUSED, step = "Paused by user")
        activityLog.record("TaskManager", "task_paused", taskId, "WARN", "Task paused")
        return true
    }

    fun resumeTask(taskId: String): Boolean {
        val flag = pausedFlags[taskId] ?: return false
        flag.set(false)
        updateTask(taskId, status = AgentTaskStatus.RUNNING, step = "Resuming…")
        activityLog.record("TaskManager", "task_resumed", taskId, "INFO", "Task resumed")
        return true
    }

    fun cancelTask(taskId: String): Boolean {
        tokens[taskId]?.cancel()
        pausedFlags[taskId]?.set(false)
        jobs.remove(taskId)?.cancel()
        val existed = updateTask(
            taskId,
            status = AgentTaskStatus.CANCELLED,
            stage = PipelineStage.IDLE,
            step = "Cancelled",
            resultSummary = "Task was cancelled."
        ) != null
        if (existed) {
            activityLog.record("TaskManager", "task_cancelled", taskId, "WARN", "Task cancelled")
        }
        return existed
    }

    fun cancelAllActive(): Int {
        val active = _tasks.value.filter {
            it.status == AgentTaskStatus.RUNNING ||
                it.status == AgentTaskStatus.QUEUED ||
                it.status == AgentTaskStatus.PAUSED ||
                it.status == AgentTaskStatus.AWAITING_CONFIRMATION
        }
        active.forEach { cancelTask(it.taskId) }
        _activePipelineStage.value = PipelineStage.IDLE
        return active.size
    }

    fun activeTask(): AgentTask? = _tasks.value.firstOrNull {
        it.status == AgentTaskStatus.RUNNING ||
            it.status == AgentTaskStatus.PAUSED ||
            it.status == AgentTaskStatus.AWAITING_CONFIRMATION ||
            it.status == AgentTaskStatus.QUEUED
    }

    fun getTask(taskId: String): AgentTask? = _tasks.value.firstOrNull { it.taskId == taskId }

    fun updateObjective(taskId: String, newObjective: String) {
        _tasks.value = _tasks.value.map {
            if (it.taskId == taskId) it.copy(objective = newObjective, updatedAtMs = System.currentTimeMillis()) else it
        }
    }

    private fun upsert(task: AgentTask) {
        _tasks.value = (listOf(task) + _tasks.value.filterNot { it.taskId == task.taskId }).take(50)
        persistAsync(task)
    }

    private fun persistAsync(task: AgentTask) {
        scope.launch(Dispatchers.IO) {
            runCatching {
                dao.upsertTask(
                    AgentTaskEntity(
                        taskId = task.taskId,
                        objective = task.objective,
                        workerRole = task.workerRole.name,
                        status = task.status.name,
                        priority = task.priority,
                        progressPercent = task.progressPercent,
                        currentStep = task.currentStep,
                        resultSummary = task.resultSummary,
                        createdAtMillis = task.createdAtMs,
                        updatedAtMillis = task.updatedAtMs
                    )
                )
            }
        }
    }
}
