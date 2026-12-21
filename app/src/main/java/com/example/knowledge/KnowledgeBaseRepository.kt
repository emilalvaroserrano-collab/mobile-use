package com.example.knowledge

import com.example.core.database.AndroidKnowledgeEntity
import com.example.core.database.AppProfileEntity
import com.example.core.database.KnowledgeDao
import com.example.core.database.WorkflowKnowledgeEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Local Room-backed Knowledge Base providing RAG context on Android system behavior,
 * common app profiles, and self-improving verified workflow patterns.
 * Personal user screen data is never saved into workflow templates.
 */
class KnowledgeBaseRepository(
    private val dao: KnowledgeDao,
) {
    val appProfiles: Flow<List<AppProfileEntity>> = dao.observeAppProfiles()
    val workflows: Flow<List<WorkflowKnowledgeEntity>> = dao.observeWorkflows()

    suspend fun ensureSeeded() = withContext(Dispatchers.IO) {
        if (dao.countAndroidKnowledge() > 0) return@withContext
        val now = System.currentTimeMillis()
        dao.upsertAndroidKnowledge(
            listOf(
                AndroidKnowledgeEntity(
                    id = "android_nav_priority",
                    topic = "Action Priority Order",
                    keywords = "priority intent accessibility gesture coordinate fallback",
                    content = "Always prefer (1) native Android Intent/API, (2) Accessibility node action, (3) Accessibility gesture, and (4) Vision coordinate fallback.",
                    minApiLevel = 24,
                    priority = 100
                ),
                AndroidKnowledgeEntity(
                    id = "android_settings_intents",
                    topic = "Android Settings Shortcuts",
                    keywords = "wifi bluetooth battery display accessibility settings notification sound",
                    content = "Use open_settings(section) for Wi-Fi, Bluetooth, Display, Sound, Battery, Accessibility, Overlay, or Apps instead of manually navigating home screen.",
                    minApiLevel = 24,
                    priority = 95
                ),
                AndroidKnowledgeEntity(
                    id = "android_global_actions",
                    topic = "Global Navigation",
                    keywords = "back home recents notifications quick settings dialog dismiss",
                    content = "Use perform_global_action for Home, Back, Recents, Notifications shade, Quick Settings, or dismissing modal dialogs.",
                    minApiLevel = 24,
                    priority = 90
                ),
                AndroidKnowledgeEntity(
                    id = "android_security_rules",
                    topic = "Protected Windows & Credentials",
                    keywords = "password pin otp secure window bank payment confirmation",
                    content = "Never read, log, or send password/OTP fields. Stop and request explicit user confirmation before sending messages, posting, deleting data, or making purchases.",
                    minApiLevel = 24,
                    priority = 100
                ),
                AndroidKnowledgeEntity(
                    id = "android_recovery",
                    topic = "UI Recovery & Stuck Detection",
                    keywords = "stuck dialog popup retry scroll recover permission",
                    content = "If an action produces no screen change twice, refresh screen snapshot, check for dialogs/permission prompts, scroll or try Back, and report honestly if blocked.",
                    minApiLevel = 24,
                    priority = 85
                ),
            )
        )
        dao.upsertAppProfiles(
            listOf(
                AppProfileEntity(
                    packageName = "com.android.settings",
                    appName = "Settings",
                    category = "System",
                    versionSeen = "system",
                    knownDeepLinks = "android.settings.WIFI_SETTINGS, android.settings.BLUETOOTH_SETTINGS, android.settings.DISPLAY_SETTINGS",
                    navigationHints = "Search bar at top; scrollable categorized list. Prefer native open_settings tool.",
                    reliabilityScore = 0.95f,
                    updatedAtMillis = now
                ),
                AppProfileEntity(
                    packageName = "com.android.chrome",
                    appName = "Chrome",
                    category = "Browser",
                    versionSeen = "unknown",
                    knownDeepLinks = "https://",
                    navigationHints = "Use open_deep_link(https://...) to load a URL directly. Address bar editable for search.",
                    reliabilityScore = 0.90f,
                    updatedAtMillis = now
                ),
                AppProfileEntity(
                    packageName = "com.google.android.apps.maps",
                    appName = "Google Maps",
                    category = "Navigation",
                    versionSeen = "unknown",
                    knownDeepLinks = "geo:0,0?q=",
                    navigationHints = "Prefer geo: deep links for search/directions instead of manual typing.",
                    reliabilityScore = 0.90f,
                    updatedAtMillis = now
                ),
                AppProfileEntity(
                    packageName = "com.google.android.deskclock",
                    appName = "Clock",
                    category = "Productivity",
                    versionSeen = "unknown",
                    knownDeepLinks = "ACTION_SET_ALARM, ACTION_SET_TIMER",
                    navigationHints = "Use native set_alarm / set_timer tools rather than tapping Clock UI.",
                    reliabilityScore = 0.96f,
                    updatedAtMillis = now
                ),
                AppProfileEntity(
                    packageName = "com.google.android.gm",
                    appName = "Gmail",
                    category = "Email",
                    versionSeen = "unknown",
                    knownDeepLinks = "mailto:",
                    navigationHints = "Always require explicit user confirmation before tapping Send on any email.",
                    reliabilityScore = 0.85f,
                    updatedAtMillis = now
                ),
                AppProfileEntity(
                    packageName = "com.google.android.apps.messaging",
                    appName = "Messages",
                    category = "Communication",
                    versionSeen = "unknown",
                    knownDeepLinks = "smsto:",
                    navigationHints = "Always require explicit user confirmation before sending SMS/chat messages.",
                    reliabilityScore = 0.85f,
                    updatedAtMillis = now
                ),
            )
        )
    }

    suspend fun retrieveContextForGoal(goal: String): String = withContext(Dispatchers.IO) {
        val tokens = goal.lowercase()
            .split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 3 }
            .distinct()
            .take(5)
        if (tokens.isEmpty()) return@withContext ""

        val sysHits = tokens.flatMap { dao.searchAndroidKnowledge(it) }.distinctBy { it.id }.take(4)
        val appHits = tokens.flatMap { dao.searchAppProfiles(it) }.distinctBy { it.packageName }.take(3)
        val wfHits = tokens.flatMap { dao.searchWorkflows(it) }.distinctBy { it.id }.take(3)

        buildString {
            if (sysHits.isNotEmpty()) {
                appendLine("Android Guidance:")
                sysHits.forEach { appendLine("- ${it.topic}: ${it.content}") }
            }
            if (appHits.isNotEmpty()) {
                appendLine("Known App Profiles:")
                appHits.forEach { appendLine("- ${it.appName} (${it.packageName}): ${it.navigationHints}") }
            }
            if (wfHits.isNotEmpty()) {
                appendLine("Prior Verified Workflows:")
                wfHits.forEach { appendLine("- ${it.title} [conf=${"%.2f".format(it.confidence)}]: ${it.stepsSummary}") }
            }
        }.trim()
    }

    suspend fun recordWorkflowOutcome(
        goal: String,
        targetApp: String,
        stepsSummary: String,
        succeeded: Boolean,
    ) = withContext(Dispatchers.IO) {
        val normalizedId = "wf_${targetApp.lowercase().replace(Regex("[^a-z0-9]+"), "_")}_${goal.lowercase().hashCode()}"
        val existing = dao.getWorkflowById(normalizedId)
        val succ = (existing?.successCount ?: 0) + if (succeeded) 1 else 0
        val fail = (existing?.failureCount ?: 0) + if (!succeeded) 1 else 0
        val conf = (succ + 1f) / (succ + fail + 2f)
        dao.upsertWorkflow(
            WorkflowKnowledgeEntity(
                id = existing?.id ?: normalizedId.ifBlank { "wf_${UUID.randomUUID().toString().take(8)}" },
                title = goal.take(64),
                targetApp = targetApp.ifBlank { "system" },
                goalKeywords = goal.lowercase().take(120),
                stepsSummary = stepsSummary.take(280),
                successCount = succ,
                failureCount = fail,
                confidence = conf,
                updatedAtMillis = System.currentTimeMillis()
            )
        )
    }
}
