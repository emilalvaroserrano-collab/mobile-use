package com.example.features.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.common.SUPPORTED_CHAT_MODELS
import com.example.core.common.SUPPORTED_VOICES
import com.example.core.common.ThemeMode
import com.example.core.diagnostics.DiagnosticsManager
import com.example.features.chat.NovaViewModel
import com.example.ui.theme.NovaCyan
import com.example.ui.theme.NovaMint

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: NovaViewModel,
    onSignOut: () -> Unit,
    onOpenMobileControl: () -> Unit = {},
    onOpenProviders: () -> Unit = {},
    onOpenActivityConsole: () -> Unit = {},
) {
    val context = LocalContext.current
    val profile by viewModel.userProfile.collectAsStateWithLifecycle()
    val local by viewModel.localSettings.collectAsStateWithLifecycle()
    val composer by viewModel.composer.collectAsStateWithLifecycle()
    val diagnostics by DiagnosticsManager.snapshot.collectAsStateWithLifecycle()

    var sysInstructionDraft by remember { mutableStateOf("") }
    LaunchedEffect(profile?.systemInstruction) {
        if (sysInstructionDraft.isBlank() && !profile?.systemInstruction.isNullOrBlank()) {
            sysInstructionDraft = profile?.systemInstruction.orEmpty()
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        item {
            Text("Settings", style = MaterialTheme.typography.headlineMedium)
            Text(
                text = profile?.email ?: profile?.displayName ?: "Authenticated Google Workspace",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Mobile Control & Multi-Model Orchestration
        item {
            SettingsCard("Mobile Control & AI Orchestration") {
                SettingsNavRow(
                    icon = Icons.Rounded.AccessibilityNew,
                    title = "Enable Mobile Control",
                    subtitle = "Accessibility, screen capture, overlay & permissions",
                    testTag = "open_mobile_control_button",
                    onClick = onOpenMobileControl
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                SettingsNavRow(
                    icon = Icons.Rounded.Hub,
                    title = "AI Workers & Model Providers",
                    subtitle = "7 specialist workers, Keystore API keys & routing",
                    testTag = "open_providers_button",
                    onClick = onOpenProviders
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                SettingsNavRow(
                    icon = Icons.Rounded.Terminal,
                    title = "Activity & Dev Console",
                    subtitle = "Live pipeline, task controls, logs & Emergency Stop",
                    testTag = "open_activity_console_button",
                    onClick = onOpenActivityConsole
                )
            }
        }

        // Model Configuration
        item {
            SettingsCard("Model & Connection") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SUPPORTED_CHAT_MODELS.forEach { m ->
                        FilterChip(
                            selected = (profile?.preferredModel ?: "gemini-4-hydrogen") == m.id,
                            onClick = { viewModel.updatePreferredModel(m.id) },
                            label = { Text(m.label.removePrefix("Gemini ")) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                ToggleRow(
                    title = "Google Search Grounding",
                    subtitle = "Use gemini-helium live web citations",
                    checked = profile?.groundingEnabled ?: true,
                    onCheckedChange = { viewModel.updateGroundingEnabled(it) }
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = { viewModel.runConnectionTest() },
                        modifier = Modifier.testTag("test_connection_button")
                    ) {
                        Icon(Icons.Rounded.NetworkCheck, null)
                        Spacer(Modifier.width(6.dp))
                        Text("Test Connection")
                    }
                    composer.connectionTestResult?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = NovaMint, modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        // Voice Presets
        item {
            SettingsCard("Voice & Appearance") {
                Text("Live API Voice Preset", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SUPPORTED_VOICES.forEach { v ->
                        FilterChip(
                            selected = (profile?.preferredVoice ?: "Bodi") == v.id,
                            onClick = { viewModel.updatePreferredVoice(v.id) },
                            label = { Text(v.displayName) }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("Theme", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = ThemeMode.fromRaw(profile?.themeMode) == mode,
                            onClick = { viewModel.updateThemeMode(mode) },
                            label = { Text(mode.label) }
                        )
                    }
                }
            }
        }

        // System Instruction
        item {
            SettingsCard("System Instruction") {
                OutlinedTextField(
                    value = sysInstructionDraft,
                    onValueChange = { sysInstructionDraft = it },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { viewModel.updateSystemInstruction(sysInstructionDraft) },
                    modifier = Modifier.testTag("save_system_instruction_button")
                ) {
                    Text("Save Instruction")
                }
            }
        }

        // Audio & Vision
        item {
            SettingsCard("Audio & Vision Tuning") {
                ToggleRow("Echo Cancellation (AEC)", "Hardware echo removal", local.echoCancellation) {
                    viewModel.updateLocalSettings { s -> s.copy(echoCancellation = it) }
                }
                ToggleRow("Noise Suppression", "Filter background noise", local.noiseSuppression) {
                    viewModel.updateLocalSettings { s -> s.copy(noiseSuppression = it) }
                }
                ToggleRow("Live Captions", "Show real-time transcript in Live mode", profile?.liveCaptionsEnabled ?: true) {
                    viewModel.updateLiveCaptionsPref(it)
                }
                ToggleRow("Adaptive Bandwidth", "Auto-scale frame rate on slow links", local.adaptiveBandwidth) {
                    viewModel.updateLocalSettings { s -> s.copy(adaptiveBandwidth = it) }
                }
                Spacer(Modifier.height(6.dp))
                Text("Camera Vision FPS: ${local.cameraFps}", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = local.cameraFps.toFloat(),
                    onValueChange = { v -> viewModel.updateLocalSettings { s -> s.copy(cameraFps = v.toInt()) } },
                    valueRange = 1f..5f,
                    steps = 3
                )
                Text("JPEG Compression Quality: ${local.jpegQuality}%", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = local.jpegQuality.toFloat(),
                    onValueChange = { v -> viewModel.updateLocalSettings { s -> s.copy(jpegQuality = v.toInt()) } },
                    valueRange = 35f..95f
                )
                ToggleRow(
                    title = "Floating Conversation Orb",
                    subtitle = "Display quick-launch bubble over apps",
                    checked = local.floatingOrbEnabled,
                    onCheckedChange = { enable ->
                        if (enable && !Settings.canDrawOverlays(context)) {
                            val intent = Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:${context.packageName}")
                            )
                            context.startActivity(intent)
                        } else {
                            viewModel.setFloatingOrb(enable)
                        }
                    }
                )
            }
        }

        // Developer Diagnostics
        item {
            SettingsCard("Developer Diagnostics") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.BugReport, null, tint = NovaCyan)
                    Spacer(Modifier.width(8.dp))
                    Text("State: ${diagnostics.connectionState.label} • ${diagnostics.activeModel}", style = MaterialTheme.typography.labelLarge)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Session: ${diagnostics.activeSessionId}\n" +
                        "Latency: ${diagnostics.lastLatencyMs}ms (avg ${diagnostics.avgLatencyMs}ms)\n" +
                        "Requests: ${diagnostics.totalRequests} | Errors: ${diagnostics.errorCount}\n" +
                        "Audio Tx/Rx: ${diagnostics.audioFramesSent} / ${diagnostics.audioChunksReceived}\n" +
                        "Camera/Screen Frames: ${diagnostics.visionFramesSent} / ${diagnostics.screenFramesSent}\n" +
                        "Tool Calls: ${diagnostics.toolCallsExecuted}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        val report = DiagnosticsManager.exportReport()
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, report)
                        }
                        context.startActivity(Intent.createChooser(intent, "Export Diagnostic Report"))
                    }
                ) {
                    Icon(Icons.Rounded.Share, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Export Diagnostic Report")
                }
            }
        }

        // Account
        item {
            HorizontalDivider()
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onSignOut,
                modifier = Modifier.fillMaxWidth().testTag("sign_out_button")
            ) {
                Icon(Icons.AutoMirrored.Rounded.Logout, null)
                Spacer(Modifier.width(8.dp))
                Text("Sign out")
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingsNavRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    testTag: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        color = androidx.compose.ui.graphics.Color.Transparent,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = NovaCyan)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
