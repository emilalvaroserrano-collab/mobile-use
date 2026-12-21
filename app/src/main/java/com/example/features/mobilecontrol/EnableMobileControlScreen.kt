package com.example.features.mobilecontrol

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.androidnative.privileged.RootCapabilityDetector
import com.example.core.permissions.CapabilityEntry
import com.example.core.permissions.CapabilityStatus
import com.example.core.permissions.PermissionCategory
import com.example.features.chat.NovaViewModel
import com.example.ui.theme.NovaCyan
import com.example.ui.theme.NovaMint
import com.example.ui.theme.NovaRose

@Composable
fun EnableMobileControlScreen(
    viewModel: NovaViewModel,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val capabilities by viewModel.permissionManager.capabilities.collectAsStateWithLifecycle()
    val opMode by viewModel.permissionManager.operationMode.collectAsStateWithLifecycle()
    val testResults = remember { mutableStateMapOf<PermissionCategory, String>() }
    var rootAuthorized by remember { mutableStateOf(RootCapabilityDetector.userAuthorizedDiagnostics) }

    val runtimeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshPermissions()
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        viewModel.refreshPermissions()
    }

    val requiredCount = capabilities.count { it.category.requiredForMobileControl }
    val grantedRequired = capabilities.count { it.category.requiredForMobileControl && it.status == CapabilityStatus.GRANTED }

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
            IconButton(onClick = onBack, modifier = Modifier.testTag("mobile_control_back_button")) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Enable Mobile Control", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(
                    "$grantedRequired/$requiredCount core capabilities active • Mode: ${opMode.label}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = { viewModel.refreshPermissions() }, modifier = Modifier.testTag("refresh_permissions_button")) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Recheck permissions")
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(Icons.Rounded.AccessibilityNew, null, tint = NovaCyan, modifier = Modifier.size(28.dp))
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("Consent-First Native Control", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Nova uses official Android Accessibility, MediaProjection, and Intents. Password fields are never read or logged, and consequential actions require your confirmation.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            items(capabilities, key = { it.category.name }) { entry ->
                CapabilityCard(
                    entry = entry,
                    testResult = testResults[entry.category],
                    onEnable = {
                        val runtime = entry.runtimePermission
                        if (runtime != null && entry.status != CapabilityStatus.GRANTED) {
                            runtimeLauncher.launch(runtime)
                        } else {
                            viewModel.permissionManager.openSettingsFor(entry.category)
                        }
                    },
                    onTest = {
                        val (_, msg) = viewModel.permissionManager.runSelfTest(entry.category)
                        testResults[entry.category] = msg
                    }
                )
            }

            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Security, null, tint = NovaCyan)
                            Spacer(Modifier.width(8.dp))
                            Text("Isolated Privileged Module", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            opMode.description + " Arbitrary root shell commands are permanently disabled.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Authorize read-only root diagnostics", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Switch(
                                checked = rootAuthorized,
                                onCheckedChange = {
                                    rootAuthorized = it
                                    RootCapabilityDetector.userAuthorizedDiagnostics = it
                                    viewModel.refreshPermissions()
                                }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun CapabilityCard(
    entry: CapabilityEntry,
    testResult: String?,
    onEnable: () -> Unit,
    onTest: () -> Unit,
) {
    val badgeColor = when (entry.status) {
        CapabilityStatus.GRANTED -> NovaMint
        CapabilityStatus.MISSING, CapabilityStatus.REVOKED -> NovaRose
        CapabilityStatus.OPTIONAL -> NovaCyan
        CapabilityStatus.UNSUPPORTED -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    entry.category.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    color = badgeColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            if (entry.status == CapabilityStatus.GRANTED) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = badgeColor,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(entry.status.label, style = MaterialTheme.typography.labelSmall, color = badgeColor)
                    }
                }
            }

            Spacer(Modifier.height(6.dp))
            Text(entry.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Text("Revoke: ${entry.revokeHint}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            if (testResult != null) {
                Spacer(Modifier.height(6.dp))
                Text(testResult, style = MaterialTheme.typography.labelSmall, color = NovaCyan)
            }

            if (entry.category != PermissionCategory.DEVICE_OWNER && entry.category != PermissionCategory.ROOT_DIAGNOSTICS) {
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onEnable,
                        modifier = Modifier.testTag("enable_${entry.category.name.lowercase()}")
                    ) {
                        Text(if (entry.status == CapabilityStatus.GRANTED) "Manage" else "Enable")
                    }
                    if (entry.testSupported) {
                        OutlinedButton(onClick = onTest) {
                            Text("Test")
                        }
                    }
                }
            }
        }
    }
}
