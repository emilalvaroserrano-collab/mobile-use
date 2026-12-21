package com.example.features.activity

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.execution.AgentTaskStatus
import com.example.execution.PipelineStage
import com.example.features.chat.NovaViewModel
import com.example.ui.theme.NovaCyan
import com.example.ui.theme.NovaMint
import com.example.ui.theme.NovaRose

@Composable
fun ActivityConsoleScreen(
    viewModel: NovaViewModel,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val tasks by viewModel.taskManager.tasks.collectAsStateWithLifecycle()
    val logs by viewModel.activityLog.logs.collectAsStateWithLifecycle()
    val pipelineStage by viewModel.taskManager.activePipelineStage.collectAsStateWithLifecycle()

    var search by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf("ALL") }

    val filteredLogs = remember(logs, search, statusFilter) {
        logs.filter { item ->
            val matchStatus = statusFilter == "ALL" || item.status.equals(statusFilter, ignoreCase = true)
            val q = search.trim().lowercase()
            val matchQuery = q.isEmpty() ||
                item.action.lowercase().contains(q) ||
                item.workerRole.lowercase().contains(q) ||
                item.details.lowercase().contains(q)
            matchStatus && matchQuery
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("activity_back_button")) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Activity & Dev Console", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text("Live redacted execution stream", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(
                onClick = { viewModel.orchestrator.emergencyStop() },
                colors = ButtonDefaults.textButtonColors(contentColor = NovaRose),
                modifier = Modifier.testTag("console_emergency_stop")
            ) {
                Icon(Icons.Rounded.Stop, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Stop All")
            }
        }

        // Pipeline status strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            PipelineStage.entries.filter { it != PipelineStage.IDLE }.forEach { stage ->
                val active = stage == pipelineStage
                Surface(
                    color = if (active) NovaCyan.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        stage.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (active) NovaCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Filter actions or workers…") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = {
                    val json = viewModel.activityLog.exportAsJson()
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("Nova Activity JSON", json))
                }
            ) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy JSON logs")
            }
            IconButton(
                onClick = {
                    val report = viewModel.activityLog.exportDiagnosticSummary()
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, report)
                    }
                    context.startActivity(Intent.createChooser(intent, "Export Activity Report"))
                }
            ) {
                Icon(Icons.Rounded.Share, contentDescription = "Export activity report")
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf("ALL", "INFO", "SUCCESS", "WARN", "ERROR").forEach { status ->
                FilterChip(
                    selected = statusFilter == status,
                    onClick = { statusFilter = status },
                    label = { Text(status) }
                )
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            if (tasks.isNotEmpty()) {
                item {
                    Text("Tasks (${tasks.size})", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                items(tasks.take(5), key = { it.taskId }) { task ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "${task.workerRole.displayName} • ${task.status.label}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (task.status == AgentTaskStatus.COMPLETED) NovaMint else NovaCyan
                                )
                                Row {
                                    if (task.status == AgentTaskStatus.RUNNING) {
                                        IconButton(onClick = { viewModel.taskManager.pauseTask(task.taskId) }) {
                                            Icon(Icons.Rounded.Pause, "Pause task", modifier = Modifier.size(18.dp))
                                        }
                                    } else if (task.status == AgentTaskStatus.PAUSED) {
                                        IconButton(onClick = { viewModel.taskManager.resumeTask(task.taskId) }) {
                                            Icon(Icons.Rounded.PlayArrow, "Resume task", modifier = Modifier.size(18.dp))
                                        }
                                    }
                                    if (task.status == AgentTaskStatus.RUNNING || task.status == AgentTaskStatus.PAUSED) {
                                        IconButton(onClick = { viewModel.taskManager.cancelTask(task.taskId) }) {
                                            Icon(Icons.Rounded.Stop, "Cancel task", tint = NovaRose, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                            Text(task.objective, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Spacer(Modifier.height(4.dp))
                            LinearProgressIndicator(
                                progress = { task.progressPercent / 100f },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(task.currentStep, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            item {
                Text("Event Stream (${filteredLogs.size})", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
            if (filteredLogs.isEmpty()) {
                item {
                    Text(
                        "No activity events recorded yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                items(filteredLogs, key = { it.id }) { event ->
                    val statusColor: Color = when (event.status.uppercase()) {
                        "SUCCESS" -> NovaMint
                        "ERROR", "DENIED" -> NovaRose
                        "WARN" -> NovaCyan
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    "${event.workerRole} • ${event.action}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    "${event.status}${if (event.durationMs > 0) " ${event.durationMs}ms" else ""}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = statusColor
                                )
                            }
                            if (event.details.isNotBlank()) {
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    event.details,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                event.timeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                }
            }
        }
    }
}
