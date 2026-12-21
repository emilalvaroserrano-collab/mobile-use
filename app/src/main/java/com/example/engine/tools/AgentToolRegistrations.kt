package com.example.engine.tools

import android.graphics.Bitmap
import com.example.agents.AgentOrchestrator
import com.example.androidnative.accessibility.MobileAccessibilityService
import com.example.androidnative.application.ApplicationManager
import com.example.androidnative.privileged.PrivilegedOperationManager
import com.example.androidnative.privileged.PrivilegedToolRegistry
import com.example.core.permissions.PermissionCategory
import com.example.core.permissions.PermissionManager
import com.example.execution.TaskManager
import com.example.knowledge.KnowledgeBaseRepository
import com.example.providers.WorkerRole

/**
 * Registers the expanded Mobile-Use, App-Use, Permission, Gesture, Text Input,
 * Worker Orchestration, Knowledge Base, and isolated Privileged diagnostic tools.
 */
class AgentToolRegistrations(
    private val permissionManager: PermissionManager,
    private val applicationManager: ApplicationManager,
    private val privilegedManager: PrivilegedOperationManager,
    private val knowledgeBase: KnowledgeBaseRepository,
    private val taskManager: TaskManager,
    private val orchestrator: () -> AgentOrchestrator,
    private val latestScreenFrame: () -> Bitmap?,
    private val analyzeImage: suspend (Bitmap, String) -> String,
    private val disabledToolsProvider: () -> Set<String>,
) {
    fun registerAll(registry: ToolRegistry) {
        registerPermissionTools(registry)
        registerScreenAndAccessibilityTools(registry)
        registerTouchAndTextTools(registry)
        registerAppAndNavigationTools(registry)
        registerOrchestrationTools(registry)
        registerKnowledgeAndPrivilegedTools(registry)
    }

    private fun registerPermissionTools(registry: ToolRegistry) {
        registry.register(
            ToolDefinition(
                name = "check_capabilities",
                description = "Check granted, missing, optional, and unavailable Android permissions/capabilities.",
                category = ToolCategory.SYSTEM
            )
        ) {
            val caps = permissionManager.refresh()
            val map = caps.associate { it.category.name to it.status.label }
            val grantedCount = caps.count { it.status.label == "Enabled" }
            true to mapOf("capabilities" to map, "summary" to "$grantedCount/${caps.size} capabilities enabled")
        }

        registry.register(
            ToolDefinition(
                name = "open_permission_settings",
                description = "Open official Android settings page for a capability (ACCESSIBILITY, OVERLAY, NOTIFICATIONS, NETWORK, BLUETOOTH).",
                category = ToolCategory.SYSTEM,
                parameters = mapOf("category" to ToolRegistry.stringParam("Permission category name"))
            )
        ) { args ->
            val raw = args["category"]?.toString()?.uppercase().orEmpty()
            val cat = runCatching { PermissionCategory.valueOf(raw) }.getOrNull()
                ?: return@register false to mapOf("error" to "Unknown category: $raw")
            permissionManager.openSettingsFor(cat)
            true to mapOf("summary" to "Opened settings for ${cat.title}.")
        }
    }

    private fun registerScreenAndAccessibilityTools(registry: ToolRegistry) {
        registry.register(
            ToolDefinition(
                name = "get_screen_structure",
                description = "Read the active screen's structured Accessibility UI tree (password fields are redacted).",
                category = ToolCategory.DEVICE
            )
        ) {
            val ctrl = MobileAccessibilityService.activeController()
                ?: return@register false to mapOf("error" to "Accessibility Service is not enabled. Guide the user to Enable Mobile Control.")
            val snap = ctrl.captureScreenSnapshot()
            true to mapOf("screen" to snap.toJson().toString(), "screen_id" to snap.screenId, "summary" to snap.compactSummary())
        }

        registry.register(
            ToolDefinition(
                name = "find_ui_element",
                description = "Find visible UI elements matching a text label, content description, or resource ID.",
                category = ToolCategory.DEVICE,
                parameters = mapOf("query" to ToolRegistry.stringParam("Text or ID to search for"))
            )
        ) { args ->
            val ctrl = MobileAccessibilityService.activeController()
                ?: return@register false to mapOf("error" to "Accessibility Service is not enabled.")
            val q = args["query"]?.toString().orEmpty()
            val hits = ctrl.findUiElements(q)
            true to mapOf(
                "matches" to hits.map { it.toJson().toString() },
                "count" to hits.size,
                "summary" to "Found ${hits.size} element(s) matching '$q'"
            )
        }

        registry.register(
            ToolDefinition(
                name = "analyze_screen_layout",
                description = "Analyze the active screen using the latest MediaProjection frame or Accessibility tree.",
                category = ToolCategory.WEB,
                parameters = mapOf("question" to ToolRegistry.stringParam("What to inspect on screen")),
                optionalParameters = listOf("question")
            )
        ) { args ->
            val q = args["question"]?.toString().orEmpty().ifBlank { "Summarize what is on screen and available actions." }
            val frame = latestScreenFrame()
            if (frame != null) {
                val analysis = analyzeImage(frame, q)
                true to mapOf("analysis" to analysis, "source" to "screen_frame", "summary" to analysis.take(140))
            } else {
                val ctrl = MobileAccessibilityService.activeController()
                    ?: return@register false to mapOf("error" to "Neither screen sharing nor Accessibility Service is active.")
                val snap = ctrl.captureScreenSnapshot(maxNodes = 60)
                val labels = snap.elements.take(20).joinToString(", ") { it.label }
                true to mapOf("analysis" to "${snap.compactSummary()}. Visible: $labels", "source" to "accessibility_tree", "summary" to snap.compactSummary())
            }
        }
    }

    private fun registerTouchAndTextTools(registry: ToolRegistry) {
        registry.register(
            ToolDefinition(
                name = "tap_element",
                description = "Click a UI element by temporary ID (preferred) or visible label using Accessibility node actions.",
                category = ToolCategory.DEVICE,
                parameters = mapOf(
                    "element_id" to ToolRegistry.stringParam("Temporary ID such as el_3"),
                    "text" to ToolRegistry.stringParam("Visible button/label text"),
                    "screen_id" to ToolRegistry.stringParam("Screen ID from snapshot")
                ),
                optionalParameters = listOf("element_id", "text", "screen_id")
            )
        ) { args ->
            val ctrl = MobileAccessibilityService.activeController()
                ?: return@register false to mapOf("error" to "Accessibility Service is not enabled.")
            val id = args["element_id"]?.toString().orEmpty()
            val text = args["text"]?.toString().orEmpty()
            val screenId = args["screen_id"]?.toString()
            val (ok, msg) = when {
                id.isNotBlank() -> ctrl.clickElementById(id, screenId)
                text.isNotBlank() -> ctrl.clickElementByText(text)
                else -> false to "Provide element_id or text."
            }
            ok to mapOf("summary" to msg)
        }

        registry.register(
            ToolDefinition(
                name = "tap",
                description = "Tap screen coordinates (normalized 0.0-1.0 if normalized=true, otherwise pixels).",
                category = ToolCategory.DEVICE,
                parameters = mapOf(
                    "x" to ToolRegistry.stringParam("X coordinate"),
                    "y" to ToolRegistry.stringParam("Y coordinate"),
                    "normalized" to ToolRegistry.boolParam("True if coordinates are 0..1"),
                    "screen_id" to ToolRegistry.stringParam("Expected screen ID")
                ),
                optionalParameters = listOf("normalized", "screen_id")
            )
        ) { args ->
            val ctrl = MobileAccessibilityService.activeController()
                ?: return@register false to mapOf("error" to "Accessibility Service is not enabled.")
            val x = args["x"]?.toString()?.toFloatOrNull() ?: return@register false to mapOf("error" to "Invalid x")
            val y = args["y"]?.toString()?.toFloatOrNull() ?: return@register false to mapOf("error" to "Invalid y")
            val norm = args["normalized"]?.toString()?.toBooleanStrictOrNull() ?: false
            val res = ctrl.gestures.tap(x, y, norm, args["screen_id"]?.toString())
            res.success to mapOf("summary" to res.message)
        }

        registry.register(
            ToolDefinition(
                name = "long_press",
                description = "Long-press at screen coordinates.",
                category = ToolCategory.DEVICE,
                parameters = mapOf(
                    "x" to ToolRegistry.stringParam("X coordinate"),
                    "y" to ToolRegistry.stringParam("Y coordinate"),
                    "normalized" to ToolRegistry.boolParam("True if 0..1")
                ),
                optionalParameters = listOf("normalized")
            )
        ) { args ->
            val ctrl = MobileAccessibilityService.activeController()
                ?: return@register false to mapOf("error" to "Accessibility Service is not enabled.")
            val x = args["x"]?.toString()?.toFloatOrNull() ?: return@register false to mapOf("error" to "Invalid x")
            val y = args["y"]?.toString()?.toFloatOrNull() ?: return@register false to mapOf("error" to "Invalid y")
            val norm = args["normalized"]?.toString()?.toBooleanStrictOrNull() ?: false
            val res = ctrl.gestures.longPress(x, y, normalized = norm)
            res.success to mapOf("summary" to res.message)
        }

        registry.register(
            ToolDefinition(
                name = "scroll",
                description = "Scroll the current screen in a direction (up, down, left, right).",
                category = ToolCategory.DEVICE,
                parameters = mapOf("direction" to ToolRegistry.stringParam("up, down, left, or right"))
            )
        ) { args ->
            val ctrl = MobileAccessibilityService.activeController()
                ?: return@register false to mapOf("error" to "Accessibility Service is not enabled.")
            val dir = args["direction"]?.toString().orEmpty().ifBlank { "down" }
            val (nodeOk, nodeMsg) = ctrl.scrollElement(dir)
            if (nodeOk) return@register true to mapOf("summary" to nodeMsg)
            // Swipe fallback: scroll down drags finger up
            val swipeDir = when (dir.lowercase()) {
                "down" -> "up"
                "up" -> "down"
                "right" -> "left"
                else -> "right"
            }
            val g = ctrl.gestures.swipeDirection(swipeDir)
            g.success to mapOf("summary" to g.message)
        }

        registry.register(
            ToolDefinition(
                name = "swipe",
                description = "Swipe in a direction (up, down, left, right).",
                category = ToolCategory.DEVICE,
                parameters = mapOf("direction" to ToolRegistry.stringParam("up, down, left, or right"))
            )
        ) { args ->
            val ctrl = MobileAccessibilityService.activeController()
                ?: return@register false to mapOf("error" to "Accessibility Service is not enabled.")
            val dir = args["direction"]?.toString().orEmpty().ifBlank { "up" }
            val res = ctrl.gestures.swipeDirection(dir)
            res.success to mapOf("summary" to res.message)
        }

        registry.register(
            ToolDefinition(
                name = "input_text",
                description = "Enter text into the currently focused editable field (password fields are blocked).",
                category = ToolCategory.DEVICE,
                parameters = mapOf(
                    "text" to ToolRegistry.stringParam("Text to enter"),
                    "mode" to ToolRegistry.stringParam("replace, append, clear, or submit")
                ),
                optionalParameters = listOf("mode")
            )
        ) { args ->
            val ctrl = MobileAccessibilityService.activeController()
                ?: return@register false to mapOf("error" to "Accessibility Service is not enabled.")
            val text = args["text"]?.toString().orEmpty()
            val mode = args["mode"]?.toString()?.lowercase().orEmpty().ifBlank { "replace" }
            val node = ctrl.findFocusedEditableNode()
            val (ok, msg) = when (mode) {
                "append" -> ctrl.textInput.appendText(node, text)
                "clear" -> ctrl.textInput.clearText(node)
                "submit" -> ctrl.textInput.submitImeAction(node)
                else -> ctrl.textInput.inputText(node, text)
            }
            ok to mapOf("summary" to msg)
        }
    }

    private fun registerAppAndNavigationTools(registry: ToolRegistry) {
        registry.register(
            ToolDefinition(
                name = "list_installed_apps",
                description = "List launchable installed apps visible on the device.",
                category = ToolCategory.APPS,
                parameters = mapOf("query" to ToolRegistry.stringParam("Optional name filter")),
                optionalParameters = listOf("query")
            )
        ) { args ->
            val apps = applicationManager.listLaunchableApps(args["query"]?.toString().orEmpty())
            true to mapOf(
                "apps" to apps.take(40).map { mapOf("name" to it.label, "package" to it.packageName, "version" to it.versionName) },
                "count" to apps.size,
                "summary" to "Found ${apps.size} launchable app(s)"
            )
        }

        registry.register(
            ToolDefinition(
                name = "open_deep_link",
                description = "Open an https/http/tel/mailto/geo/smsto URI using Android Intents.",
                category = ToolCategory.APPS,
                parameters = mapOf("uri" to ToolRegistry.stringParam("Deep link URI"))
            )
        ) { args ->
            val (ok, msg) = applicationManager.openDeepLink(args["uri"]?.toString().orEmpty())
            ok to mapOf("summary" to msg)
        }

        registry.register(
            ToolDefinition(
                name = "open_app_settings",
                description = "Open the Android App Info settings screen for a package.",
                category = ToolCategory.APPS,
                parameters = mapOf("package_name" to ToolRegistry.stringParam("Android package name"))
            )
        ) { args ->
            val (ok, msg) = applicationManager.openAppSettings(args["package_name"]?.toString().orEmpty())
            ok to mapOf("summary" to msg)
        }

        registry.register(
            ToolDefinition(
                name = "perform_global_action",
                description = "Trigger Android global navigation: back, home, recents, notifications, quick_settings, power_dialog, dismiss_dialog.",
                category = ToolCategory.DEVICE,
                parameters = mapOf("action" to ToolRegistry.stringParam("Global action name"))
            )
        ) { args ->
            val ctrl = MobileAccessibilityService.activeController()
                ?: return@register false to mapOf("error" to "Accessibility Service is not enabled.")
            val (ok, msg) = ctrl.performGlobal(args["action"]?.toString().orEmpty())
            ok to mapOf("summary" to msg)
        }
    }

    private fun registerOrchestrationTools(registry: ToolRegistry) {
        registry.register(
            ToolDefinition(
                name = "delegate_task",
                description = "Delegate a multi-step task asynchronously to a specialist worker (PLANNER, MOBILE_USE, APP_USE, VISION, SYSTEM, RESEARCH, VERIFICATION) without blocking voice.",
                category = ToolCategory.SYSTEM,
                parameters = mapOf(
                    "objective" to ToolRegistry.stringParam("Clear goal for the specialist worker"),
                    "worker" to ToolRegistry.stringParam("Worker role name"),
                    "target_app" to ToolRegistry.stringParam("Optional target app name or package")
                ),
                optionalParameters = listOf("worker", "target_app")
            )
        ) { args ->
            val obj = args["objective"]?.toString().orEmpty()
            if (obj.isBlank()) return@register false to mapOf("error" to "Objective cannot be blank.")
            val worker = args["worker"]?.toString().orEmpty().ifBlank { "MOBILE_USE" }
            val app = args["target_app"]?.toString().orEmpty()
            val task = orchestrator().delegateTask(
                objective = obj,
                workerName = worker,
                targetApp = app,
                disabledTools = disabledToolsProvider()
            )
            true to mapOf(
                "task_id" to task.taskId,
                "worker" to task.workerRole.displayName,
                "status" to task.status.name,
                "summary" to "Delegated to ${task.workerRole.displayName} (${task.taskId}). I'll report progress as it runs."
            )
        }

        registry.register(
            ToolDefinition(
                name = "get_task_status",
                description = "Get status and progress for a delegated background task.",
                category = ToolCategory.SYSTEM,
                parameters = mapOf("task_id" to ToolRegistry.stringParam("Task ID")),
                optionalParameters = listOf("task_id")
            )
        ) { args ->
            val id = args["task_id"]?.toString().orEmpty()
            val task = if (id.isNotBlank()) taskManager.getTask(id) else taskManager.activeTask()
            if (task == null) return@register false to mapOf("error" to "No matching task found.")
            true to mapOf(
                "task_id" to task.taskId,
                "status" to task.status.label,
                "progress" to task.progressPercent,
                "step" to task.currentStep,
                "result" to task.resultSummary,
                "summary" to "${task.taskId} [${task.status.label}] ${task.progressPercent}%: ${task.currentStep}"
            )
        }

        registry.register(
            ToolDefinition(
                name = "pause_task",
                description = "Pause an active background agent task.",
                category = ToolCategory.SYSTEM,
                parameters = mapOf("task_id" to ToolRegistry.stringParam("Task ID")),
                optionalParameters = listOf("task_id")
            )
        ) { args ->
            val id = args["task_id"]?.toString().orEmpty().ifBlank { taskManager.activeTask()?.taskId.orEmpty() }
            val ok = taskManager.pauseTask(id)
            ok to mapOf("summary" to if (ok) "Paused task $id" else "No running task to pause.")
        }

        registry.register(
            ToolDefinition(
                name = "resume_task",
                description = "Resume a paused background agent task.",
                category = ToolCategory.SYSTEM,
                parameters = mapOf("task_id" to ToolRegistry.stringParam("Task ID")),
                optionalParameters = listOf("task_id")
            )
        ) { args ->
            val id = args["task_id"]?.toString().orEmpty().ifBlank { taskManager.activeTask()?.taskId.orEmpty() }
            val ok = taskManager.resumeTask(id)
            ok to mapOf("summary" to if (ok) "Resumed task $id" else "No paused task to resume.")
        }

        registry.register(
            ToolDefinition(
                name = "cancel_task",
                description = "Cancel an active background agent task immediately.",
                category = ToolCategory.SYSTEM,
                parameters = mapOf("task_id" to ToolRegistry.stringParam("Task ID")),
                optionalParameters = listOf("task_id")
            )
        ) { args ->
            val id = args["task_id"]?.toString().orEmpty().ifBlank { taskManager.activeTask()?.taskId.orEmpty() }
            val ok = taskManager.cancelTask(id)
            ok to mapOf("summary" to if (ok) "Cancelled task $id" else "No active task to cancel.")
        }

        registry.register(
            ToolDefinition(
                name = "get_available_workers",
                description = "List all 7 specialist worker roles and their capabilities.",
                category = ToolCategory.SYSTEM
            )
        ) {
            val workers = WorkerRole.entries.map {
                mapOf("id" to it.name, "name" to it.displayName, "description" to it.description)
            }
            true to mapOf("workers" to workers, "summary" to "${workers.size} specialist workers available.")
        }
    }

    private fun registerKnowledgeAndPrivilegedTools(registry: ToolRegistry) {
        registry.register(
            ToolDefinition(
                name = "search_knowledge_base",
                description = "Query the local Android & application workflow knowledge base.",
                category = ToolCategory.MEMORY,
                parameters = mapOf("query" to ToolRegistry.stringParam("Keywords or app name"))
            )
        ) { args ->
            val ctx = knowledgeBase.retrieveContextForGoal(args["query"]?.toString().orEmpty())
            true to mapOf(
                "context" to ctx.ifBlank { "No matching local knowledge found." },
                "summary" to if (ctx.isNotBlank()) "Retrieved local workflow knowledge" else "No matches"
            )
        }

        registry.register(
            ToolDefinition(
                name = "get_device_security_posture",
                description = "Read isolated device operation mode (Standard / Managed / Authorized Root) and Android security patch status.",
                category = ToolCategory.SYSTEM
            )
        ) {
            val data = privilegedManager.getDeviceSecurityPosture()
            true to (data + ("allowed_privileged_ops" to PrivilegedToolRegistry.ALLOWED_OPERATIONS))
        }
    }
}
