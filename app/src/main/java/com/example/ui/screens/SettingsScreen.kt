package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.voice.TtsVoiceOption
import com.example.core.voice.WakeEngineStatus
import com.example.data.local.AssistantLanguage
import com.example.data.local.FridaySettings
import com.example.data.local.WakeEngineMode
import com.example.ui.theme.DeepCyanContainer
import com.example.ui.theme.DeepGlassSurface
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.MidnightDeck
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SilverMist
import com.example.ui.theme.StarlightWhite
import com.example.ui.theme.SubtleOutline
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: FridaySettings,
    wakeEngineStatus: WakeEngineStatus,
    availableVoices: List<TtsVoiceOption>,
    voskImportMessage: String?,
    isVoiceMatchRecording: Boolean,
    voiceMatchStep: Int,
    voiceMatchScore: Float?,
    voiceMatchStatus: String,
    onUpdateUserName: (String) -> Unit,
    onUpdateWakePhrases: (String) -> Unit,
    onUpdateWakeEnabled: (Boolean) -> Unit,
    onUpdateWakeSensitivity: (Float) -> Unit,
    onUpdateWakeEngineMode: (WakeEngineMode) -> Unit,
    onUpdateLanguage: (AssistantLanguage) -> Unit,
    onImportVoskZip: (Uri) -> Unit,
    onUpdateTtsVoice: (String) -> Unit,
    onUpdateTtsRate: (Float) -> Unit,
    onUpdateTtsPitch: (Float) -> Unit,
    onUpdateWhisperMode: (Boolean) -> Unit,
    onUpdateVoiceMatchEnabled: (Boolean) -> Unit,
    onRecordVoiceMatchSample: () -> Unit,
    onVerifyVoiceMatch: () -> Unit,
    onClearVoiceProfile: () -> Unit,
    onTestVoice: () -> Unit,
    onUpdateConfirmBeforeCall: (Boolean) -> Unit,
    onUpdateLockScreenRestrict: (Boolean) -> Unit,
    onUpdateFloatingBubble: (Boolean) -> Unit,
    onUpdateFollowUpMode: (Boolean) -> Unit,
    onUpdateProactiveEnabled: (Boolean) -> Unit,
    onUpdateAppAgentEnabled: (Boolean) -> Unit,
    onUpdateLowBatteryThreshold: (Int) -> Unit,
    onOpenRoutines: () -> Unit,
    onOpenPrivacyDashboard: () -> Unit,
    onOpenDebugConsole: () -> Unit,
    onOpenThingsToSay: () -> Unit,
    onReplayOnboarding: () -> Unit
) {
    val context = LocalContext.current
    var nameDraft by remember(settings.userName) { mutableStateOf(settings.userName) }
    var wakeDraft by remember(settings.wakePhrasesRaw) { mutableStateOf(settings.wakePhrasesRaw) }
    var voiceMenuExpanded by remember { mutableStateOf(false) }

    val zipPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onImportVoskZip(uri)
    }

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
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.headlineMedium,
                    color = StarlightWhite
                )
            }

            // 1. Identity & Wake Word
            item {
                SettingsSectionCard(title = "Identity & Wake Word") {
                    OutlinedTextField(
                        value = nameDraft,
                        onValueChange = { nameDraft = it },
                        label = { Text("Your Name") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ElectricCyan,
                            unfocusedBorderColor = SubtleOutline
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_name_input")
                    )

                    OutlinedTextField(
                        value = wakeDraft,
                        onValueChange = { wakeDraft = it },
                        label = { Text("Wake Phrases (comma-separated)") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ElectricCyan,
                            unfocusedBorderColor = SubtleOutline
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_wake_phrase_input")
                    )

                    Button(
                        onClick = {
                            onUpdateUserName(nameDraft)
                            onUpdateWakePhrases(wakeDraft)
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = ObsidianVoid),
                        modifier = Modifier
                            .align(Alignment.End)
                            .testTag("settings_save_identity_button")
                    ) {
                        Text("Save Changes", fontWeight = FontWeight.Bold)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Hands-Free Wake Listening", style = MaterialTheme.typography.titleMedium, color = StarlightWhite)
                            Text("Keep Friday awake in the background", style = MaterialTheme.typography.bodySmall, color = SilverMist)
                        }
                        Switch(
                            checked = settings.wakeWordEnabled,
                            onCheckedChange = onUpdateWakeEnabled,
                            colors = SwitchDefaults.colors(checkedThumbColor = ObsidianVoid, checkedTrackColor = ElectricCyan)
                        )
                    }

                    Text(
                        text = "Wake Sensitivity · ${(settings.wakeSensitivity * 100).toInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = ElectricCyan
                    )
                    Slider(
                        value = settings.wakeSensitivity,
                        onValueChange = onUpdateWakeSensitivity,
                        valueRange = 0.25f..0.95f,
                        colors = SliderDefaults.colors(thumbColor = ElectricCyan, activeTrackColor = ElectricCyan)
                    )
                }
            }

            // 2. Wake Engine (Vosk Offline / On-Device STT)
            item {
                SettingsSectionCard(title = "Wake Engine (Swappable Architecture)") {
                    Text(
                        text = "Active: ${wakeEngineStatus.activeEngineName}",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (wakeEngineStatus.voskModelInstalled) EmeraldOk else ElectricCyan
                    )
                    WakeEngineMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onUpdateWakeEngineMode(mode) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = settings.wakeEngineMode == mode,
                                onClick = { onUpdateWakeEngineMode(mode) },
                                colors = RadioButtonDefaults.colors(selectedColor = ElectricCyan)
                            )
                            Text(mode.label, style = MaterialTheme.typography.bodyMedium, color = StarlightWhite)
                        }
                    }

                    OutlinedButton(
                        onClick = { zipPicker.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, ElectricCyan),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.FolderZip, contentDescription = null, tint = ElectricCyan)
                        Spacer(Modifier.padding(4.dp))
                        Text(
                            text = if (wakeEngineStatus.voskModelInstalled) "Replace Vosk Offline Model (.zip)" else "Import Vosk Offline Model (.zip)",
                            color = ElectricCyan
                        )
                    }
                    if (!voskImportMessage.isNullOrBlank()) {
                        Text(voskImportMessage, style = MaterialTheme.typography.bodySmall, color = EmeraldOk)
                    }
                }
            }

            // 3. Voice & Speech (Indian English Female Default)
            item {
                SettingsSectionCard(title = "Friday's Voice") {
                    Box {
                        val selectedLabel = availableVoices.firstOrNull { it.name == settings.ttsVoiceName }?.displayLabel
                            ?: "Default (Indian English Female)"
                        OutlinedButton(
                            onClick = { voiceMenuExpanded = true },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, SubtleOutline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, tint = ElectricCyan)
                            Spacer(Modifier.padding(4.dp))
                            Text(selectedLabel, color = StarlightWhite)
                        }
                        DropdownMenu(
                            expanded = voiceMenuExpanded,
                            onDismissRequest = { voiceMenuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Auto · Indian English Female") },
                                onClick = {
                                    onUpdateTtsVoice("")
                                    voiceMenuExpanded = false
                                }
                            )
                            availableVoices.take(20).forEach { voice ->
                                DropdownMenuItem(
                                    text = { Text(voice.displayLabel) },
                                    onClick = {
                                        onUpdateTtsVoice(voice.name)
                                        voiceMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    Text(
                        text = String.format(Locale.US, "Speech Speed · %.2fx", settings.ttsSpeechRate),
                        style = MaterialTheme.typography.labelMedium,
                        color = ElectricCyan
                    )
                    Slider(
                        value = settings.ttsSpeechRate,
                        onValueChange = onUpdateTtsRate,
                        valueRange = 0.7f..1.6f,
                        colors = SliderDefaults.colors(thumbColor = ElectricCyan, activeTrackColor = ElectricCyan)
                    )

                    Text(
                        text = String.format(Locale.US, "Voice Pitch · %.2f", settings.ttsPitch),
                        style = MaterialTheme.typography.labelMedium,
                        color = ElectricCyan
                    )
                    Slider(
                        value = settings.ttsPitch,
                        onValueChange = onUpdateTtsPitch,
                        valueRange = 0.75f..1.45f,
                        colors = SliderDefaults.colors(thumbColor = ElectricCyan, activeTrackColor = ElectricCyan)
                    )

                    Button(
                        onClick = onTestVoice,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = ObsidianVoid),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("test_voice_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null)
                        Spacer(Modifier.padding(4.dp))
                        Text("Test Friday's Voice", fontWeight = FontWeight.Bold)
                    }
                }
            }

            // 3.5 Smart Intelligence & Automation (Phase 4)
            item {
                SettingsSectionCard(title = "Smart Intelligence & Automation") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Follow-Up Conversation Mode", style = MaterialTheme.typography.titleMedium, color = StarlightWhite)
                            Text(
                                "Keep listening for one quick follow-up after Friday replies—no need to repeat the wake phrase",
                                style = MaterialTheme.typography.bodySmall,
                                color = SilverMist
                            )
                        }
                        Switch(
                            checked = settings.followUpModeEnabled,
                            onCheckedChange = onUpdateFollowUpMode,
                            colors = SwitchDefaults.colors(checkedThumbColor = ObsidianVoid, checkedTrackColor = ElectricCyan),
                            modifier = Modifier.testTag("settings_follow_up_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Proactive Friday & Auto-Triggers", style = MaterialTheme.typography.titleMedium, color = StarlightWhite)
                            Text(
                                "Run matching routines on charger/headphone plug-in, warn on low battery, and brief upcoming meetings",
                                style = MaterialTheme.typography.bodySmall,
                                color = SilverMist
                            )
                        }
                        Switch(
                            checked = settings.proactiveEnabled,
                            onCheckedChange = onUpdateProactiveEnabled,
                            colors = SwitchDefaults.colors(checkedThumbColor = ObsidianVoid, checkedTrackColor = ElectricCyan),
                            modifier = Modifier.testTag("settings_proactive_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("App Agent Mode (Experimental)", style = MaterialTheme.typography.titleMedium, color = StarlightWhite)
                            Text(
                                "Allow Gemini + Accessibility to tap, type, and navigate inside apps (pauses before payments or deletes)",
                                style = MaterialTheme.typography.bodySmall,
                                color = SilverMist
                            )
                        }
                        Switch(
                            checked = settings.appAgentEnabled,
                            onCheckedChange = onUpdateAppAgentEnabled,
                            colors = SwitchDefaults.colors(checkedThumbColor = ObsidianVoid, checkedTrackColor = ElectricCyan),
                            modifier = Modifier.testTag("settings_app_agent_switch")
                        )
                    }

                    OutlinedButton(
                        onClick = onOpenRoutines,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_open_routines_button")
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = ElectricCyan)
                        Spacer(Modifier.padding(4.dp))
                        Text("Manage Routines & Voice Shortcuts", color = ElectricCyan)
                    }
                }
            }

            // 3.7 Language, Whisper Mode & On-Device Voice Match (Phase 5)
            item {
                SettingsSectionCard(title = "Language, Whisper & Voice Match") {
                    Text(
                        text = "Assistant Language (STT, TTS & Gemini)",
                        style = MaterialTheme.typography.labelMedium,
                        color = ElectricCyan
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AssistantLanguage.entries.forEach { lang ->
                            FilterChip(
                                selected = settings.assistantLanguage == lang,
                                onClick = { onUpdateLanguage(lang) },
                                label = { Text(lang.shortLabel) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = DeepCyanContainer,
                                    selectedLabelColor = ElectricCyan
                                ),
                                modifier = Modifier.testTag("lang_chip_${lang.name.lowercase()}")
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Whisper Mode", style = MaterialTheme.typography.titleMedium, color = StarlightWhite)
                            Text(
                                "Skip chimes and reply softly at low volume (also activates automatically when you whisper)",
                                style = MaterialTheme.typography.bodySmall,
                                color = SilverMist
                            )
                        }
                        Switch(
                            checked = settings.whisperModeEnabled,
                            onCheckedChange = onUpdateWhisperMode,
                            colors = SwitchDefaults.colors(checkedThumbColor = ObsidianVoid, checkedTrackColor = ElectricCyan),
                            modifier = Modifier.testTag("settings_whisper_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("On-Device Voice Match", style = MaterialTheme.typography.titleMedium, color = StarlightWhite)
                            Text(
                                if (settings.hasVoiceProfile) "Local voiceprint enrolled (never leaves your device)" else "Enroll 3 short voice samples to recognize your voice",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (settings.hasVoiceProfile) EmeraldOk else SilverMist
                            )
                        }
                        Switch(
                            checked = settings.voiceMatchEnabled && settings.hasVoiceProfile,
                            onCheckedChange = onUpdateVoiceMatchEnabled,
                            enabled = settings.hasVoiceProfile,
                            colors = SwitchDefaults.colors(checkedThumbColor = ObsidianVoid, checkedTrackColor = ElectricCyan)
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = onRecordVoiceMatchSample,
                            enabled = !isVoiceMatchRecording,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = ObsidianVoid),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("voice_match_enroll_button")
                        ) {
                            Icon(Icons.Rounded.GraphicEq, contentDescription = null)
                            Spacer(Modifier.padding(3.dp))
                            Text(
                                text = when {
                                    isVoiceMatchRecording -> "Listening…"
                                    settings.hasVoiceProfile -> "Re-Enroll"
                                    voiceMatchStep in 1..2 -> "Sample ${voiceMatchStep + 1}/3"
                                    else -> "Enroll (3x)"
                                },
                                fontWeight = FontWeight.Bold
                            )
                        }

                        if (settings.hasVoiceProfile) {
                            OutlinedButton(
                                onClick = onVerifyVoiceMatch,
                                enabled = !isVoiceMatchRecording,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, ElectricCyan),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Test Match", color = ElectricCyan)
                            }
                        }
                    }

                    if (voiceMatchStatus.isNotBlank()) {
                        Text(
                            text = voiceMatchStatus,
                            style = MaterialTheme.typography.bodySmall,
                            color = if ((voiceMatchScore ?: 1f) >= 0.78f) EmeraldOk else SilverMist
                        )
                    }
                    if (settings.hasVoiceProfile) {
                        OutlinedButton(
                            onClick = onClearVoiceProfile,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, SubtleOutline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Clear Local Voiceprint", color = SilverMist)
                        }
                    }
                }
            }

            // 4. Safety & Power
            item {
                SettingsSectionCard(title = "Safety & Battery Protection") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Confirm Before Calling", style = MaterialTheme.typography.titleMedium, color = StarlightWhite)
                            Text("Ask for \"Yes\" before dialing any contact", style = MaterialTheme.typography.bodySmall, color = SilverMist)
                        }
                        Switch(
                            checked = settings.confirmBeforeCall,
                            onCheckedChange = onUpdateConfirmBeforeCall,
                            colors = SwitchDefaults.colors(checkedThumbColor = ObsidianVoid, checkedTrackColor = ElectricCyan)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Lock-Screen Safety Rules", style = MaterialTheme.typography.titleMedium, color = StarlightWhite)
                            Text("Block calls, messages, notifications & memory while locked (time, weather, music & flashlight still work)", style = MaterialTheme.typography.bodySmall, color = SilverMist)
                        }
                        Switch(
                            checked = settings.lockScreenRestrictSensitive,
                            onCheckedChange = onUpdateLockScreenRestrict,
                            colors = SwitchDefaults.colors(checkedThumbColor = ObsidianVoid, checkedTrackColor = ElectricCyan)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Floating Friday Bubble", style = MaterialTheme.typography.titleMedium, color = StarlightWhite)
                            Text("Draggable cyan orb over any app for instant voice & screen control", style = MaterialTheme.typography.bodySmall, color = SilverMist)
                        }
                        Switch(
                            checked = settings.floatingBubbleEnabled,
                            onCheckedChange = onUpdateFloatingBubble,
                            colors = SwitchDefaults.colors(checkedThumbColor = ObsidianVoid, checkedTrackColor = ElectricCyan)
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_VOICE_INPUT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.6f)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Default Assistant", color = ElectricCyan)
                        }
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.6f)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Screen Control", color = ElectricCyan)
                        }
                    }

                    Text(
                        text = "Pause Wake Word Below Battery · ${settings.pauseBelowBatteryPct}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = ElectricCyan
                    )
                    Slider(
                        value = settings.pauseBelowBatteryPct.toFloat(),
                        onValueChange = { onUpdateLowBatteryThreshold(it.toInt()) },
                        valueRange = 0f..35f,
                        steps = 6,
                        colors = SliderDefaults.colors(thumbColor = ElectricCyan, activeTrackColor = ElectricCyan)
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedButton(
                            onClick = onOpenPrivacyDashboard,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, EmeraldOk.copy(alpha = 0.65f)),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_open_privacy_button")
                        ) {
                            Icon(Icons.Rounded.Shield, contentDescription = null, tint = EmeraldOk)
                            Spacer(Modifier.padding(3.dp))
                            Text("Privacy Vault", color = EmeraldOk)
                        }
                        OutlinedButton(
                            onClick = onOpenDebugConsole,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.65f)),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_open_debug_button")
                        ) {
                            Icon(Icons.Rounded.BugReport, contentDescription = null, tint = ElectricCyan)
                            Spacer(Modifier.padding(3.dp))
                            Text("Debug", color = ElectricCyan)
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedButton(
                            onClick = onOpenThingsToSay,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, SubtleOutline),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Security, contentDescription = null, tint = ElectricCyan)
                            Spacer(Modifier.padding(3.dp))
                            Text("Commands", color = StarlightWhite)
                        }
                        OutlinedButton(
                            onClick = onReplayOnboarding,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, SubtleOutline),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.RestartAlt, contentDescription = null, tint = ElectricCyan)
                            Spacer(Modifier.padding(3.dp))
                            Text("Wizard", color = StarlightWhite)
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = DeepGlassSurface),
        border = BorderStroke(1.dp, SubtleOutline),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = ElectricCyan
            )
            content()
        }
    }
}
