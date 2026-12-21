package com.example.features.shell

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.features.activity.ActivityConsoleScreen
import com.example.features.chat.ChatScreen
import com.example.features.chat.NovaViewModel
import com.example.features.history.HistoryScreen
import com.example.features.live.LiveConversationScreen
import com.example.features.mobilecontrol.EnableMobileControlScreen
import com.example.features.providers.ModelProvidersScreen
import com.example.features.settings.ConnectorsScreen
import com.example.features.settings.SettingsScreen
import com.example.features.settings.SkillsScreen
import com.example.features.tools.ToolsMemoryScreen
import com.example.ui.theme.NovaOrange
import com.example.ui.theme.NovaOrangeContainer

private enum class AppTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    CHAT("Chat", Icons.Rounded.ChatBubble, Icons.Outlined.ChatBubbleOutline),
    HISTORY("History", Icons.Rounded.Forum, Icons.Outlined.Forum),
    TOOLS("Tools", Icons.Rounded.Build, Icons.Outlined.Build),
    SETTINGS("Settings", Icons.Rounded.Settings, Icons.Outlined.Settings),
}

private enum class SettingsSubScreen {
    NONE,
    MOBILE_CONTROL,
    PROVIDERS,
    ACTIVITY_CONSOLE,
    CONNECTORS,
    SKILLS,
}

@Composable
fun NovaAppShell(
    viewModel: NovaViewModel,
    onSignOut: () -> Unit,
) {
    var currentTab by remember { mutableStateOf(AppTab.CHAT) }
    var subScreen by remember { mutableStateOf(SettingsSubScreen.NONE) }
    val isLiveOpen by viewModel.isLiveScreenOpen.collectAsStateWithLifecycle()
    val pendingConfirm by viewModel.authorizationEngine.pendingConfirmation.collectAsStateWithLifecycle()

    if (currentTab != AppTab.CHAT && !isLiveOpen && subScreen == SettingsSubScreen.NONE) {
        BackHandler { currentTab = AppTab.CHAT }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isExpanded = maxWidth >= 840.dp

        if (isExpanded) {
            Row(modifier = Modifier.fillMaxSize()) {
                NavigationRail(
                    containerColor = Color(0xFF0F1014)
                ) {
                    AppTab.entries.forEach { tab ->
                        NavigationRailItem(
                            selected = currentTab == tab && subScreen == SettingsSubScreen.NONE,
                            onClick = {
                                subScreen = SettingsSubScreen.NONE
                                currentTab = tab
                            },
                            icon = {
                                Icon(
                                    if (currentTab == tab) tab.selectedIcon else tab.unselectedIcon,
                                    contentDescription = tab.label
                                )
                            },
                            label = { Text(tab.label) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = NovaOrange,
                                selectedTextColor = NovaOrange,
                                indicatorColor = NovaOrangeContainer,
                                unselectedIconColor = Color(0xFF9CA3AF),
                                unselectedTextColor = Color(0xFF9CA3AF)
                            )
                        )
                    }
                }
                VerticalDivider(color = Color(0xFF1E2028))

                when {
                    subScreen == SettingsSubScreen.MOBILE_CONTROL -> EnableMobileControlScreen(
                        viewModel = viewModel,
                        onBack = { subScreen = SettingsSubScreen.NONE }
                    )
                    subScreen == SettingsSubScreen.PROVIDERS -> ModelProvidersScreen(
                        viewModel = viewModel,
                        onBack = { subScreen = SettingsSubScreen.NONE }
                    )
                    subScreen == SettingsSubScreen.ACTIVITY_CONSOLE -> ActivityConsoleScreen(
                        viewModel = viewModel,
                        onBack = { subScreen = SettingsSubScreen.NONE }
                    )
                    subScreen == SettingsSubScreen.CONNECTORS -> ConnectorsScreen(
                        onBack = { subScreen = SettingsSubScreen.NONE }
                    )
                    subScreen == SettingsSubScreen.SKILLS -> SkillsScreen(
                        onBack = { subScreen = SettingsSubScreen.NONE }
                    )
                    currentTab == AppTab.CHAT -> {
                        Box(modifier = Modifier.width(300.dp)) {
                            HistoryScreen(
                                viewModel = viewModel,
                                onConversationSelected = { id -> viewModel.selectConversation(id) },
                                onNewChat = { viewModel.startNewConversation() }
                            )
                        }
                        VerticalDivider(color = Color(0xFF1E2028))
                        Box(modifier = Modifier.weight(1f)) {
                            ChatScreen(
                                viewModel = viewModel,
                                onOpenHistory = {},
                                onOpenLive = { viewModel.openLiveConversation() },
                                showMenuButton = false
                            )
                        }
                    }
                    currentTab == AppTab.HISTORY -> HistoryScreen(
                        viewModel = viewModel,
                        onConversationSelected = { id ->
                            viewModel.selectConversation(id)
                            currentTab = AppTab.CHAT
                        },
                        onNewChat = {
                            viewModel.startNewConversation()
                            currentTab = AppTab.CHAT
                        }
                    )
                    currentTab == AppTab.TOOLS -> ToolsMemoryScreen(viewModel)
                    currentTab == AppTab.SETTINGS -> SettingsScreen(
                        viewModel = viewModel,
                        onSignOut = onSignOut,
                        onOpenMobileControl = { subScreen = SettingsSubScreen.MOBILE_CONTROL },
                        onOpenProviders = { subScreen = SettingsSubScreen.PROVIDERS },
                        onOpenActivityConsole = { subScreen = SettingsSubScreen.ACTIVITY_CONSOLE },
                        onOpenConnectors = { subScreen = SettingsSubScreen.CONNECTORS },
                        onOpenSkills = { subScreen = SettingsSubScreen.SKILLS }
                    )
                }
            }
        } else {
            Scaffold(
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    if (subScreen == SettingsSubScreen.NONE) {
                        NavigationBar(
                            containerColor = Color(0xFF0C0D10),
                            windowInsets = WindowInsets.navigationBars
                        ) {
                            AppTab.entries.forEach { tab ->
                                NavigationBarItem(
                                    selected = currentTab == tab,
                                    onClick = { currentTab = tab },
                                    icon = {
                                        Icon(
                                            if (currentTab == tab) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label
                                        )
                                    },
                                    label = { Text(tab.label) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = NovaOrange,
                                        selectedTextColor = NovaOrange,
                                        indicatorColor = NovaOrangeContainer,
                                        unselectedIconColor = Color(0xFF9CA3AF),
                                        unselectedTextColor = Color(0xFF9CA3AF)
                                    )
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = if (subScreen == SettingsSubScreen.NONE) innerPadding.calculateBottomPadding() else 0.dp)
                ) {
                    when {
                        subScreen == SettingsSubScreen.MOBILE_CONTROL -> EnableMobileControlScreen(
                            viewModel = viewModel,
                            onBack = { subScreen = SettingsSubScreen.NONE }
                        )
                        subScreen == SettingsSubScreen.PROVIDERS -> ModelProvidersScreen(
                            viewModel = viewModel,
                            onBack = { subScreen = SettingsSubScreen.NONE }
                        )
                        subScreen == SettingsSubScreen.ACTIVITY_CONSOLE -> ActivityConsoleScreen(
                            viewModel = viewModel,
                            onBack = { subScreen = SettingsSubScreen.NONE }
                        )
                        subScreen == SettingsSubScreen.CONNECTORS -> ConnectorsScreen(
                            onBack = { subScreen = SettingsSubScreen.NONE }
                        )
                        subScreen == SettingsSubScreen.SKILLS -> SkillsScreen(
                            onBack = { subScreen = SettingsSubScreen.NONE }
                        )
                        currentTab == AppTab.CHAT -> ChatScreen(
                            viewModel = viewModel,
                            onOpenHistory = { currentTab = AppTab.HISTORY },
                            onOpenLive = { viewModel.openLiveConversation() },
                            showMenuButton = true
                        )
                        currentTab == AppTab.HISTORY -> HistoryScreen(
                            viewModel = viewModel,
                            onConversationSelected = { id ->
                                viewModel.selectConversation(id)
                                currentTab = AppTab.CHAT
                            },
                            onNewChat = {
                                viewModel.startNewConversation()
                                currentTab = AppTab.CHAT
                            }
                        )
                        currentTab == AppTab.TOOLS -> ToolsMemoryScreen(viewModel)
                        currentTab == AppTab.SETTINGS -> SettingsScreen(
                            viewModel = viewModel,
                            onSignOut = onSignOut,
                            onOpenMobileControl = { subScreen = SettingsSubScreen.MOBILE_CONTROL },
                            onOpenProviders = { subScreen = SettingsSubScreen.PROVIDERS },
                            onOpenActivityConsole = { subScreen = SettingsSubScreen.ACTIVITY_CONSOLE },
                            onOpenConnectors = { subScreen = SettingsSubScreen.CONNECTORS },
                            onOpenSkills = { subScreen = SettingsSubScreen.SKILLS }
                        )
                    }
                }
            }
        }

        // Fullscreen animated Live Voice modal overlay
        AnimatedVisibility(
            visible = isLiveOpen,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 }
        ) {
            LiveConversationScreen(
                viewModel = viewModel,
                onMinimize = { viewModel.minimizeLiveConversation() },
                onEnd = { viewModel.endLiveConversation() }
            )
        }

        // Global "NEEDS YOUR OK" Action Confirmation Dialog
        pendingConfirm?.let { req ->
            Dialog(onDismissRequest = { viewModel.authorizationEngine.denyCurrent() }) {
                Surface(
                    color = Color(0xFF1B1410),
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.5.dp, NovaOrange, RoundedCornerShape(22.dp))
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text(
                            text = "NEEDS YOUR OK",
                            style = MaterialTheme.typography.labelSmall.copy(
                                letterSpacing = 1.2.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = NovaOrange
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = req.reason,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Target: ${req.targetApp} · Say yes or tap Approve",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF9CA3AF)
                        )
                        if (req.redactedParams.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Surface(
                                color = Color(0xFF130E0A),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = req.redactedParams,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = Color(0xFFD1D5DB),
                                    modifier = Modifier.padding(8.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.authorizationEngine.denyCurrent() },
                                shape = CircleShape,
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                                modifier = Modifier
                                    .weight(1f)
                                    .border(1.dp, Color(0xFF3B3D48), CircleShape)
                                    .testTag("confirm_action_deny")
                            ) {
                                Text("Cancel")
                            }

                            Button(
                                onClick = { viewModel.authorizationEngine.approveCurrent() },
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = NovaOrange,
                                    contentColor = Color.Black
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("confirm_action_approve")
                            ) {
                                Text("Approve", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}
