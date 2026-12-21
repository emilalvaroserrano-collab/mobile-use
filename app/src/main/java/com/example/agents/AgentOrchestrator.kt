package com.example.agents

import com.example.execution.ActionAuthorizationEngine
import com.example.execution.ActivityLogManager
import com.example.execution.AgentTask
import com.example.execution.AgentTaskStatus
import com.example.execution.PipelineStage
import com.example.execution.TaskManager
import com.example.providers.WorkerRole
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Coordinates Gemini Live (primary conversational orchestrator) with background specialist workers.
 * Immediate delegation keeps voice responsive while pushing progress and verified results asynchronously.
 */
class AgentOrchestrator(
    private val scope: CoroutineScope,
    private val taskManager: TaskManager,
    private val workerRunner: SpecialistWorkerRunner,
    private val authorizationEngine: ActionAuthorizationEngine,
    private val activityLog: ActivityLogManager,
    private val onLiveUpdate: (String) -> Unit,
) {
    fun delegateTask(
        objective: String,
        workerName: String = "MOBILE_USE",
        targetApp: String = "",
        priority: Int = 1,
        disabledTools: Set<String> = emptySet(),
    ): AgentTask {
        authorizationEngine.clearEmergencyStop()
        val role = resolveWorkerRole(workerName, objective)
        val task = taskManager.createTask(objective = objective, role = role, priority = priority)

        val job = scope.launch(Dispatchers.IO) {
            val startMs = System.currentTimeMillis()
            taskManager.updateTask(
                task.taskId,
                status = AgentTaskStatus.RUNNING,
                progress = 5,
                step = "Starting ${role.displayName} worker",
                stage = PipelineStage.OBSERVE
            )
            onLiveUpdate("[Background task ${task.taskId} started] ${role.displayName}: ${task.objective}")

            try {
                val result = workerRunner.runWorker(
                    role = role,
                    ctx = WorkerContext(
                        taskId = task.taskId,
                        objective = task.objective,
                        targetApp = targetApp,
                        token = taskManager.tokenFor(task.taskId),
                        disabledTools = disabledTools,
                        onProgress = { pct, step, stage ->
                            taskManager.updateTask(
                                taskId = task.taskId,
                                progress = pct,
                                step = step,
                                stage = stage,
                                appendHistory = step
                            )
                        }
                    )
                )

                val duration = System.currentTimeMillis() - startMs
                val finalStatus = if (result.success) AgentTaskStatus.COMPLETED else AgentTaskStatus.FAILED
                taskManager.updateTask(
                    taskId = task.taskId,
                    status = finalStatus,
                    progress = if (result.success) 100 else taskManager.getTask(task.taskId)?.progressPercent ?: 50,
                    step = result.summary.take(120),
                    stage = if (result.success) PipelineStage.COMPLETE else PipelineStage.IDLE,
                    resultSummary = result.summary
                )
                activityLog.record(
                    workerRole = role.displayName,
                    action = "task_finished",
                    target = task.taskId,
                    status = if (result.success) "SUCCESS" else "ERROR",
                    details = result.summary,
                    taskId = task.taskId,
                    durationMs = duration
                )
                onLiveUpdate(
                    "[Background task ${task.taskId} ${finalStatus.label}] ${result.summary}"
                )
            } catch (e: CancellationException) {
                taskManager.updateTask(task.taskId, status = AgentTaskStatus.CANCELLED, stage = PipelineStage.IDLE, step = "Cancelled")
                throw e
            } catch (e: Exception) {
                val msg = e.localizedMessage ?: "Unexpected worker failure."
                taskManager.updateTask(
                    task.taskId,
                    status = AgentTaskStatus.FAILED,
                    stage = PipelineStage.IDLE,
                    step = msg.take(100),
                    resultSummary = msg
                )
                activityLog.record(role.displayName, "task_exception", task.taskId, "ERROR", msg, task.taskId)
                onLiveUpdate("[Background task ${task.taskId} Failed] $msg")
            }
        }
        taskManager.registerJob(task.taskId, job)
        return task
    }

    fun emergencyStop() {
        authorizationEngine.triggerEmergencyStop()
        val count = taskManager.cancelAllActive()
        activityLog.record("EmergencyStop", "emergency_stop", "all", "WARN", "Cancelled $count active task(s) and denied pending actions.")
        onLiveUpdate("[Emergency Stop] Halted $count active task(s) and returned control to user.")
    }

    private fun resolveWorkerRole(raw: String, objective: String): WorkerRole {
        val norm = raw.trim().uppercase()
        WorkerRole.entries.firstOrNull { it.name == norm || it.displayName.uppercase() == norm }?.let { return it }
        val lower = objective.lowercase()
        return when {
            listOf("search", "look up", "research", "news", "latest").any { lower.contains(it) } -> WorkerRole.RESEARCH
            listOf("screen", "what's on", "describe", "read screen", "camera").any { lower.contains(it) } -> WorkerRole.VISION
            listOf("battery", "permission", "capability", "device info", "security").any { lower.contains(it) } -> WorkerRole.SYSTEM
            listOf("verify", "check if").any { lower.contains(it) } -> WorkerRole.VERIFICATION
            listOf("open app", "launch", "deep link").any { lower.contains(it) } -> WorkerRole.APP_USE
            else -> WorkerRole.MOBILE_USE
        }
    }
}
