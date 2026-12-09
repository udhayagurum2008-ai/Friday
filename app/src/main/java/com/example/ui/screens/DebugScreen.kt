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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.diagnostics.TelemetryEvent
import com.example.core.voice.FridayState
import com.example.core.voice.WakeEngineStatus
import com.example.data.local.FridaySettings
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.DeepGlassSurface
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.MidnightDeck
import com.example.ui.theme.NeuralIndigo
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SilverMist
import com.example.ui.theme.SlateMuted
import com.example.ui.theme.StarlightWhite
import com.example.ui.theme.SubtleOutline

@Composable
fun DebugScreen(
    settings: FridaySettings,
    assistantState: FridayState,
    wakeEngineStatus: WakeEngineStatus,
    orbAmplitude: Float,
    isOnline: Boolean,
    registeredCommandCount: Int,
    lastVoiceMatchScore: Float?,
    telemetryEvents: List<TelemetryEvent>,
    onBack: () -> Unit,
    onSimulateParse: (String) -> String,
    onClearTelemetry: () -> Unit
) {
    BackHandler { onBack() }

    var sandboxQuery by remember { mutableStateOf("Ok Friday torch podu") }
    var sandboxResult by remember { mutableStateOf("Tap Test Parse to inspect offline routing without running actions.") }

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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("debug_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = ElectricCyan
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.debug_console_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = StarlightWhite
                        )
                        Text(
                            text = "Live audio RMS, offline parser sandbox & runtime trace",
                            style = MaterialTheme.typography.bodySmall,
                            color = SilverMist
                        )
                    }
                    IconButton(onClick = onClearTelemetry) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear debug logs", tint = SilverMist)
                    }
                }
            }

            // Runtime Telemetry Summary
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = DeepGlassSurface),
                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.4f)),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.BugReport, contentDescription = null, tint = ElectricCyan)
                            Text("ENGINE STATUS", style = MaterialTheme.typography.labelSmall, color = ElectricCyan)
                        }
                        TelemetryKv("State", assistantState.displayLabel)
                        TelemetryKv("Wake Engine", wakeEngineStatus.activeEngineName)
                        TelemetryKv("Language", "${settings.assistantLanguage.label} (${settings.assistantLanguage.localeTag})")
                        TelemetryKv("Network / Privacy", if (settings.localOnlyPrivacyMode) "LOCAL-ONLY LOCKED" else if (isOnline) "Online (Gemini ready)" else "Offline")
                        TelemetryKv("Whisper / App Agent", "Whisper=${if (settings.whisperModeEnabled) "ON" else "Auto"} · Agent=${if (settings.appAgentEnabled) "ON" else "OFF"}")
                        TelemetryKv("Registered Commands", "$registeredCommandCount plugins")
                        TelemetryKv(
                            "Voice Match",
                            when {
                                !settings.hasVoiceProfile -> "Not enrolled"
                                lastVoiceMatchScore != null -> "Enrolled · Last score ${(lastVoiceMatchScore * 100).toInt()}%"
                                else -> "Enrolled (${if (settings.voiceMatchEnabled) "Enabled" else "Paused"})"
                            }
                        )

                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "Live Mic RMS Level · ${(orbAmplitude * 100).toInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = SilverMist
                        )
                        LinearProgressIndicator(
                            progress = { orbAmplitude.coerceIn(0f, 1f) },
                            color = ElectricCyan,
                            trackColor = ElevatedSlate,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                        )
                    }
                }
            }

            // Offline Parser Sandbox
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = DeepGlassSurface),
                    border = BorderStroke(1.dp, NeuralIndigo.copy(alpha = 0.45f)),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("OFFLINE PARSER SANDBOX (DRY RUN)", style = MaterialTheme.typography.labelSmall, color = NeuralIndigo)
                        OutlinedTextField(
                            value = sandboxQuery,
                            onValueChange = { sandboxQuery = it },
                            label = { Text("Test phrase (English, Tanglish, Hinglish)") },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = ElectricCyan,
                                unfocusedBorderColor = SubtleOutline
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("debug_sandbox_input")
                        )
                        Button(
                            onClick = { sandboxResult = onSimulateParse(sandboxQuery) },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = ObsidianVoid),
                            modifier = Modifier.testTag("debug_test_parse_button")
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Test Parse", fontWeight = FontWeight.Bold)
                        }
                        Surface(
                            color = ElevatedSlate,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = sandboxResult,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = StarlightWhite,
                                modifier = Modifier
                                    .padding(12.dp)
                                    .testTag("debug_sandbox_output")
                            )
                        }
                    }
                }
            }

            // Live Event Stream Header
            item {
                Text(
                    text = "LIVE EVENT STREAM (${telemetryEvents.size})",
                    style = MaterialTheme.typography.labelSmall,
                    color = ElectricCyan,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            if (telemetryEvents.isEmpty()) {
                item {
                    Surface(
                        color = DeepGlassSurface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, SubtleOutline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No events logged in this session yet. Speak or run a command to see live routing traces.",
                            style = MaterialTheme.typography.bodySmall,
                            color = SlateMuted,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(telemetryEvents, key = { it.id }) { ev ->
                    val tagColor = when {
                        ev.isError -> CoralAlert
                        ev.category == "GEMINI" -> NeuralIndigo
                        ev.category == "AGENT" -> AmberWarn
                        ev.category == "WAKE" -> EmeraldOk
                        else -> ElectricCyan
                    }
                    Surface(
                        color = DeepGlassSurface,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, SubtleOutline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${ev.timestampLabel}  [${ev.category}]",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = tagColor,
                                    fontWeight = FontWeight.Bold
                                )
                                ev.latencyMs?.let { ms ->
                                    Text(
                                        text = "${ms}ms",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                        color = SilverMist
                                    )
                                }
                            }
                            Text(
                                text = ev.message,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = StarlightWhite
                            )
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun TelemetryKv(k: String, v: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(k, style = MaterialTheme.typography.bodySmall, color = SilverMist)
        Text(v, style = MaterialTheme.typography.labelMedium, color = StarlightWhite)
    }
}
