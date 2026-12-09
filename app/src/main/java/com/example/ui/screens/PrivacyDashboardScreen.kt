package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.EnhancedEncryption
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.FridaySettings
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.CoralContainer
import com.example.ui.theme.DeepGlassSurface
import com.example.ui.theme.DeepIndigoContainer
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.MidnightDeck
import com.example.ui.theme.NeuralIndigo
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SilverMist
import com.example.ui.theme.StarlightWhite
import com.example.ui.theme.SubtleOutline

@Composable
fun PrivacyDashboardScreen(
    settings: FridaySettings,
    messageCount: Int,
    memoryCount: Int,
    routineCount: Int,
    shortcutCount: Int,
    onBack: () -> Unit,
    onToggleLocalOnlyMode: (Boolean) -> Unit,
    onToggleLockScreenSafety: (Boolean) -> Unit,
    onClearHistory: () -> Unit,
    onClearMemories: () -> Unit,
    onClearVoiceProfile: () -> Unit
) {
    BackHandler { onBack() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(ObsidianVoid, MidnightDeck, ObsidianVoid))),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 620.dp),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("privacy_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = ElectricCyan
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.privacy_dashboard_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = StarlightWhite
                        )
                        Text(
                            text = "Transparent control over on-device vs cloud processing",
                            style = MaterialTheme.typography.bodySmall,
                            color = SilverMist
                        )
                    }
                    Icon(Icons.Rounded.Shield, contentDescription = null, tint = EmeraldOk)
                }
            }

            // Data Processing Audit
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = DeepGlassSurface),
                    border = BorderStroke(1.dp, EmeraldOk.copy(alpha = 0.45f)),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(color = EmeraldContainer, shape = CircleShape) {
                                Text(
                                    text = "100% ON-DEVICE",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = EmeraldOk,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                            Icon(Icons.Rounded.EnhancedEncryption, contentDescription = null, tint = EmeraldOk, modifier = Modifier.size(18.dp))
                        }
                        Text(
                            text = "• Wake word listening (Vosk offline / On-Device STT) never records or uploads background audio.\n" +
                                "• Offline command parser handles apps, flashlight, volume, alarms, timers, battery, and shortcuts locally.\n" +
                                "• Personal Memory is AES-256-GCM encrypted via Android Keystore before saving to Room.\n" +
                                "• ML Kit OCR, QR scanning, and Language ID run strictly on-device.\n" +
                                "• Voice Match stores only a 5-number acoustic signature locally—zero audio clips saved.",
                            style = MaterialTheme.typography.bodySmall,
                            color = StarlightWhite
                        )
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = DeepGlassSurface),
                    border = BorderStroke(1.dp, NeuralIndigo.copy(alpha = 0.45f)),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(color = DeepIndigoContainer, shape = CircleShape) {
                            Text(
                                text = if (settings.localOnlyPrivacyMode) "CLOUD PAUSED (LOCAL-ONLY ON)" else "CLOUD ONLY WHEN NEEDED",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (settings.localOnlyPrivacyMode) EmeraldOk else NeuralIndigo,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                        Text(
                            text = if (settings.localOnlyPrivacyMode) {
                                "All cloud Gemini traffic is currently blocked. Only on-device commands and local data are active."
                            } else {
                                "Only complex questions, Live Conversation, Screen Vision explanations, and experimental App Agent send text or a requested screenshot to Gemini via Firebase AI Logic."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = SilverMist
                        )
                    }
                }
            }

            // Hard Privacy Switches
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = DeepGlassSurface),
                    border = BorderStroke(1.dp, SubtleOutline),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text("PRIVACY GUARDRAILS", style = MaterialTheme.typography.labelSmall, color = ElectricCyan)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.CloudOff, contentDescription = null, tint = ElectricCyan)
                                Column {
                                    Text("Local-Only Privacy Mode", style = MaterialTheme.typography.titleMedium, color = StarlightWhite)
                                    Text("Block all Gemini cloud calls; stay 100% on-device", style = MaterialTheme.typography.bodySmall, color = SilverMist)
                                }
                            }
                            Switch(
                                checked = settings.localOnlyPrivacyMode,
                                onCheckedChange = onToggleLocalOnlyMode,
                                colors = SwitchDefaults.colors(checkedThumbColor = ObsidianVoid, checkedTrackColor = EmeraldOk),
                                modifier = Modifier.testTag("privacy_local_only_switch")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.Lock, contentDescription = null, tint = ElectricCyan)
                                Column {
                                    Text("Lock-Screen Safety Rules", style = MaterialTheme.typography.titleMedium, color = StarlightWhite)
                                    Text("Require unlock before calls, SMS, WhatsApp, or memories", style = MaterialTheme.typography.bodySmall, color = SilverMist)
                                }
                            }
                            Switch(
                                checked = settings.lockScreenRestrictSensitive,
                                onCheckedChange = onToggleLockScreenSafety,
                                colors = SwitchDefaults.colors(checkedThumbColor = ObsidianVoid, checkedTrackColor = ElectricCyan)
                            )
                        }
                    }
                }
            }

            // Stored On-Device Inventory & Instant Wipe
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = DeepGlassSurface),
                    border = BorderStroke(1.dp, SubtleOutline),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("LOCAL DATA INVENTORY", style = MaterialTheme.typography.labelSmall, color = ElectricCyan)

                        Surface(color = ElevatedSlate, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                DataCountRow("Saved Conversation Messages", "$messageCount")
                                DataCountRow("AES-256 Encrypted Memories", "$memoryCount")
                                DataCountRow("Custom Routines & Shortcuts", "$routineCount routines · $shortcutCount shortcuts")
                                DataCountRow(
                                    "On-Device Voiceprint",
                                    if (settings.hasVoiceProfile) "Enrolled (Local)" else "Not enrolled"
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onClearHistory,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, CoralAlert.copy(alpha = 0.65f)),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = CoralContainer.copy(alpha = 0.35f),
                                    contentColor = CoralAlert
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("privacy_clear_history_btn")
                            ) {
                                Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Wipe Chats", style = MaterialTheme.typography.labelMedium)
                            }

                            OutlinedButton(
                                onClick = onClearMemories,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, CoralAlert.copy(alpha = 0.65f)),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = CoralContainer.copy(alpha = 0.35f),
                                    contentColor = CoralAlert
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("privacy_clear_memories_btn")
                            ) {
                                Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Wipe Vault", style = MaterialTheme.typography.labelMedium)
                            }
                        }

                        if (settings.hasVoiceProfile) {
                            OutlinedButton(
                                onClick = onClearVoiceProfile,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, CoralAlert.copy(alpha = 0.65f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.VerifiedUser, contentDescription = null, tint = CoralAlert, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Delete Local Voiceprint", color = CoralAlert)
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(14.dp)) }
        }
    }
}

@Composable
private fun DataCountRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = SilverMist)
        Text(value, style = MaterialTheme.typography.labelMedium, color = StarlightWhite, fontWeight = FontWeight.SemiBold)
    }
}
