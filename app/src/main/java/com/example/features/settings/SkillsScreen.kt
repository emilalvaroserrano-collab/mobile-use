package com.example.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.NovaOrange
import com.example.ui.theme.NovaOrangeGlow
import com.example.ui.theme.SpaceGroteskFamily

data class RoutineSkillItem(
    val id: String,
    val title: String,
    val phrase: String,
    val actionChain: String,
    val note: String,
    val enabled: Boolean,
    val requiresApproval: Boolean = false,
)

@Composable
fun SkillsScreen(
    onBack: () -> Unit,
) {
    var teachMode by remember { mutableStateOf("Show me once") }
    var skills by remember {
        mutableStateOf(
            listOf(
                RoutineSkillItem(
                    id = "pauwi",
                    title = "Pauwi na ako",
                    phrase = "\"pauwi na ako\"",
                    actionChain = "WhatsApp → Kim → Send",
                    note = "4 steps · asks before sending",
                    enabled = true
                ),
                RoutineSkillItem(
                    id = "morning",
                    title = "Morning brief",
                    phrase = "\"good morning, Max\"",
                    actionChain = "Calendar → Gmail → Read aloud",
                    note = "Daily overview & weather summary",
                    enabled = true
                ),
                RoutineSkillItem(
                    id = "focus",
                    title = "Focus mode",
                    phrase = "\"focus mode\"",
                    actionChain = "Do Not Disturb → Brightness 40%",
                    note = "Silences non-essential notifications",
                    enabled = true
                ),
                RoutineSkillItem(
                    id = "lofi",
                    title = "Lofi break",
                    phrase = "\"lofi break\"",
                    actionChain = "YouTube → Timer 15 min",
                    note = "Opens lofi chill playlist and sets timer",
                    enabled = true
                ),
                RoutineSkillItem(
                    id = "bill",
                    title = "Pay electric bill",
                    phrase = "\"bayaran ang kuryente\"",
                    actionChain = "Meralco / GCash → Validate amount",
                    note = "Checks billing invoice & prepares payment",
                    enabled = true,
                    requiresApproval = true
                ),
            )
        )
    }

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
                    modifier = Modifier.testTag("skills_back_button")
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
                        text = "Skills",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontFamily = SpaceGroteskFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = Color.White
                    )
                    Text(
                        text = "Routines Max runs on one phrase.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFF9CA3AF)
                    )
                }
            }
        }

        // "Teach a new skill" card with segmented toggle
        item {
            Surface(
                color = Color(0xFF141519),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, Color(0xFF262832), RoundedCornerShape(20.dp))
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Text(
                        text = "Teach a new skill",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF1B1C22), RoundedCornerShape(14.dp))
                            .padding(4.dp)
                    ) {
                        listOf("Show me once", "Describe it").forEach { mode ->
                            val selected = teachMode == mode
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) NovaOrange else Color.Transparent)
                                    .clickable { teachMode = mode }
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = mode,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) Color.Black else Color(0xFF9CA3AF),
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }
                }
            }
        }

        items(skills, key = { it.id }) { item ->
            RoutineSkillCard(
                item = item,
                onToggle = { isChecked ->
                    skills = skills.map { if (it.id == item.id) it.copy(enabled = isChecked) else it }
                }
            )
        }
    }
}

@Composable
private fun RoutineSkillCard(
    item: RoutineSkillItem,
    onToggle: (Boolean) -> Unit,
) {
    Surface(
        color = Color(0xFF141519),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Color(0xFF22242C), RoundedCornerShape(18.dp))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = item.phrase,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFF9CA3AF)
                    )
                }

                if (item.requiresApproval) {
                    Surface(
                        color = Color(0xFF2D1808),
                        shape = CircleShape,
                        modifier = Modifier.border(1.dp, NovaOrange.copy(alpha = 0.5f), CircleShape)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Lock, null, tint = NovaOrange, modifier = Modifier.size(12.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "needs Approve tap",
                                fontSize = 11.sp,
                                color = NovaOrange,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                } else {
                    Switch(
                        checked = item.enabled,
                        onCheckedChange = onToggle,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = NovaOrange,
                            uncheckedThumbColor = Color(0xFF6B7280),
                            uncheckedTrackColor = Color(0xFF1F2128)
                        )
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            Text(
                text = item.actionChain,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = NovaOrangeGlow
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = item.note,
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF6B7280)
            )
        }
    }
}
