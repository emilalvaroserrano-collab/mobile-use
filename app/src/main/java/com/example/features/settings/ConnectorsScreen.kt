package com.example.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.NovaOrange
import com.example.ui.theme.NovaOrangeBright
import com.example.ui.theme.NovaSuccessGreen
import com.example.ui.theme.SpaceGroteskFamily

data class ConnectorItem(
    val id: String,
    val name: String,
    val detail: String,
    val icon: ImageVector,
    val isConnected: Boolean,
)

@Composable
fun ConnectorsScreen(
    onBack: () -> Unit,
) {
    var searchQuery by remember { mutableStateOf("") }
    var connectors by remember {
        mutableStateOf(
            listOf(
                ConnectorItem("gmail", "Gmail", "Connected", Icons.Rounded.Email, true),
                ConnectorItem("gcal", "Google Calendar", "Connected", Icons.Rounded.CalendarToday, true),
                ConnectorItem("gdrive", "Google Drive", "Connected", Icons.Rounded.Folder, true),
                ConnectorItem("notion", "Notion", "Workspace pages & databases", Icons.Rounded.Storage, false),
                ConnectorItem("spotify", "Spotify", "Playback, queues & playlists", Icons.Rounded.MusicNote, false),
                ConnectorItem("homeassistant", "Home Assistant", "Lights, thermostats & scenes", Icons.Rounded.Home, false),
                ConnectorItem("github", "GitHub", "Repos, PRs & commit reviews", Icons.Rounded.Storage, false),
            )
        )
    }

    val connectedList = connectors.filter { it.isConnected }
    val availableList = connectors.filter { !it.isConnected }
        .filter { searchQuery.isBlank() || it.name.contains(searchQuery, ignoreCase = true) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        // Top header
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("connectors_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White
                    )
                }
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(
                        text = "Connectors",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontFamily = SpaceGroteskFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = Color.White
                    )
                    Text(
                        text = "Let Max use your accounts directly.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFF9CA3AF)
                    )
                }
            }
        }

        // Search Bar
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search connectors…", color = Color(0xFF6B7280)) },
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = Color(0xFF9CA3AF)) },
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Color(0xFF141519),
                    unfocusedContainerColor = Color(0xFF141519),
                    focusedBorderColor = NovaOrange,
                    unfocusedBorderColor = Color(0xFF262832),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Connected Section
        item {
            Text(
                text = "CONNECTED · ${connectedList.size}",
                style = MaterialTheme.typography.labelSmall.copy(
                    letterSpacing = 1.2.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = Color(0xFF9CA3AF),
                modifier = Modifier.padding(top = 8.dp)
            )
        }

        items(connectedList.size) { index ->
            val item = connectedList[index]
            ConnectorCard(
                item = item,
                onToggle = {
                    connectors = connectors.map { if (it.id == item.id) it.copy(isConnected = false) else it }
                }
            )
        }

        // Available Section
        item {
            Text(
                text = "AVAILABLE",
                style = MaterialTheme.typography.labelSmall.copy(
                    letterSpacing = 1.2.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = Color(0xFF9CA3AF),
                modifier = Modifier.padding(top = 12.dp)
            )
        }

        items(availableList.size) { index ->
            val item = availableList[index]
            ConnectorCard(
                item = item,
                onToggle = {
                    connectors = connectors.map { if (it.id == item.id) it.copy(isConnected = true) else it }
                }
            )
        }

        // Add MCP Server Button
        item {
            OutlinedButton(
                onClick = {},
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = Color(0xFF141519),
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
                    .border(1.dp, Color(0xFF2C2E38), RoundedCornerShape(16.dp))
                    .testTag("add_mcp_server_button")
            ) {
                Icon(Icons.Rounded.Add, null, tint = NovaOrange, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Add an MCP server", fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun ConnectorCard(
    item: ConnectorItem,
    onToggle: () -> Unit,
) {
    Surface(
        color = Color(0xFF141519),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Color(0xFF22242C), RoundedCornerShape(18.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .background(Color(0xFF1F2129), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = null,
                        tint = if (item.isConnected) NovaOrange else Color(0xFF9CA3AF),
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = item.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF9CA3AF)
                    )
                }
            }

            if (item.isConnected) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .background(NovaOrange, CircleShape)
                )
            } else {
                OutlinedButton(
                    onClick = onToggle,
                    shape = CircleShape,
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = Color(0xFF1B1C22),
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .border(1.dp, Color(0xFF2E313C), CircleShape)
                        .height(36.dp)
                ) {
                    Text("Connect", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}
