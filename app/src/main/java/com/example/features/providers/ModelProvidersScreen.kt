package com.example.features.providers

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.features.chat.NovaViewModel
import com.example.providers.ProviderConfig
import com.example.providers.ProviderType
import com.example.providers.WorkerRole
import com.example.ui.theme.NovaCyan
import com.example.ui.theme.NovaMint
import com.example.ui.theme.NovaRose
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ModelProvidersScreen(
    viewModel: NovaViewModel,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val scope = rememberCoroutineScope()
    val router = viewModel.providerRouter
    val configs by router.configStore.configs.collectAsStateWithLifecycle()
    val assignments by router.configStore.assignments.collectAsStateWithLifecycle()
    val metrics by router.metrics.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }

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
            IconButton(onClick = onBack, modifier = Modifier.testTag("providers_back_button")) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Column {
                Text("AI Workers & Providers", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text("Keystore-encrypted credentials & routing", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        TabRow(selectedTabIndex = selectedTab) {
            Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Workers (7)") })
            Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Providers") })
        }

        if (selectedTab == 0) {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(WorkerRole.entries, key = { it.name }) { role ->
                    val assignment = assignments[role] ?: return@items
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(role.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text(role.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(
                                    checked = assignment.enabled,
                                    onCheckedChange = { router.configStore.updateWorkerAssignment(assignment.copy(enabled = it)) }
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Text("Primary Provider", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(4.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                ProviderType.entries.filter { (configs[it]?.enabled == true) || it.isBuiltIn }.forEach { pt ->
                                    FilterChip(
                                        selected = assignment.primaryProvider == pt,
                                        onClick = {
                                            val defaultModel = configs[pt]?.defaultModel ?: pt.defaultModel
                                            router.configStore.updateWorkerAssignment(
                                                assignment.copy(primaryProvider = pt, primaryModel = defaultModel)
                                            )
                                        },
                                        label = { Text(pt.label.substringBefore(" (")) }
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Active model: ${assignment.primaryModel} • Fallback: ${assignment.fallbackProvider.label.substringBefore(" (")}",
                                style = MaterialTheme.typography.labelSmall,
                                color = NovaCyan
                            )
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(ProviderType.entries, key = { it.name }) { type ->
                    val cfg = configs[type] ?: ProviderConfig(type)
                    val m = metrics[type]
                    ProviderConfigCard(
                        type = type,
                        config = cfg,
                        maskedKey = router.configStore.maskedKey(type),
                        healthOk = m?.lastHealthOk,
                        healthMessage = m?.lastHealthMessage,
                        metricsSummary = if ((m?.requestCount ?: 0L) > 0L) {
                            "Reqs: ${m?.requestCount} | OK: ${m?.successCount} | Avg: ${m?.avgLatencyMs}ms | Tokens: ${m?.totalTokens}"
                        } else null,
                        onUpdateConfig = { router.configStore.updateProviderConfig(it) },
                        onSaveApiKey = { router.configStore.saveApiKey(type, it) },
                        onTest = { scope.launch { router.testProvider(type) } }
                    )
                }
            }
        }
    }
}

@Composable
private fun ProviderConfigCard(
    type: ProviderType,
    config: ProviderConfig,
    maskedKey: String,
    healthOk: Boolean?,
    healthMessage: String?,
    metricsSummary: String?,
    onUpdateConfig: (ProviderConfig) -> Unit,
    onSaveApiKey: (String) -> Unit,
    onTest: () -> Unit,
) {
    var apiKeyDraft by remember { mutableStateOf("") }
    var endpointDraft by remember(config.endpointUrl) { mutableStateOf(config.endpointUrl) }
    var modelDraft by remember(config.defaultModel) { mutableStateOf(config.defaultModel) }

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
                Column(modifier = Modifier.weight(1f)) {
                    Text(type.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (type.isBuiltIn) "Built-in via Firebase AI Logic" else "HTTPS endpoint • Keystore encrypted",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (!type.isBuiltIn) {
                    Switch(
                        checked = config.enabled,
                        onCheckedChange = { onUpdateConfig(config.copy(enabled = it)) }
                    )
                }
            }

            if (!type.isBuiltIn) {
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = endpointDraft,
                    onValueChange = { endpointDraft = it },
                    label = { Text("HTTPS Endpoint URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = modelDraft,
                    onValueChange = { modelDraft = it },
                    label = { Text("Model ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (type.requiresApiKey) {
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = apiKeyDraft,
                        onValueChange = { apiKeyDraft = it },
                        label = { Text("API Key ($maskedKey)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        leadingIcon = { Icon(Icons.Rounded.Key, null) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Allow redacted screen context", style = MaterialTheme.typography.bodySmall)
                    Switch(
                        checked = config.allowScreenContext,
                        onCheckedChange = { onUpdateConfig(config.copy(allowScreenContext = it)) }
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!type.isBuiltIn) {
                    Button(
                        onClick = {
                            onUpdateConfig(config.copy(endpointUrl = endpointDraft.trim(), defaultModel = modelDraft.trim()))
                            if (apiKeyDraft.isNotBlank()) {
                                onSaveApiKey(apiKeyDraft)
                                apiKeyDraft = ""
                            }
                        }
                    ) {
                        Text("Save")
                    }
                }
                OutlinedButton(onClick = onTest) {
                    Icon(Icons.Rounded.NetworkCheck, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Test")
                }
            }

            if (healthMessage != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    healthMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (healthOk == true) NovaMint else NovaRose
                )
            }
            if (metricsSummary != null) {
                Spacer(Modifier.height(4.dp))
                Text(metricsSummary, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
