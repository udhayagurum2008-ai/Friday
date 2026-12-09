package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.RoutineEntity
import com.example.data.local.RoutineTriggerType
import com.example.data.local.VoiceShortcutEntity
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.DeepCyanContainer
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
import com.example.ui.theme.SlateMuted
import com.example.ui.theme.StarlightWhite
import com.example.ui.theme.SubtleOutline

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RoutinesScreen(
    routines: List<RoutineEntity>,
    shortcuts: List<VoiceShortcutEntity>,
    onBack: () -> Unit,
    onRunRoutine: (RoutineEntity) -> Unit,
    onToggleRoutineEnabled: (Long, Boolean) -> Unit,
    onSaveRoutine: (name: String, triggerPhrase: String, triggerType: RoutineTriggerType, stepsRaw: String) -> Unit,
    onDeleteRoutine: (Long) -> Unit,
    onRunShortcutCommand: (String) -> Unit,
    onSaveShortcut: (spokenPhrase: String, mappedCommand: String) -> Unit,
    onDeleteShortcut: (Long) -> Unit
) {
    BackHandler { onBack() }

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Routines, 1 = Voice Shortcuts
    var showAddRoutineDialog by remember { mutableStateOf(false) }
    var showAddShortcutDialog by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(ObsidianVoid, MidnightDeck, ObsidianVoid))),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 620.dp)
        ) {
            // Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("routines_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        tint = ElectricCyan
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.routines_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = StarlightWhite
                    )
                    Text(
                        text = "Multi-step voice automations & custom phrase triggers",
                        style = MaterialTheme.typography.bodySmall,
                        color = SilverMist
                    )
                }
            }

            // Tab Filter Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilterChip(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    label = { Text("Routines (${routines.size})") },
                    leadingIcon = {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = DeepCyanContainer,
                        selectedLabelColor = ElectricCyan,
                        selectedLeadingIconColor = ElectricCyan,
                        containerColor = DeepGlassSurface,
                        labelColor = SilverMist
                    ),
                    modifier = Modifier.testTag("tab_routines_chip")
                )

                FilterChip(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    label = { Text("Voice Shortcuts (${shortcuts.size})") },
                    leadingIcon = {
                        Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = DeepIndigoContainer,
                        selectedLabelColor = NeuralIndigo,
                        selectedLeadingIconColor = NeuralIndigo,
                        containerColor = DeepGlassSurface,
                        labelColor = SilverMist
                    ),
                    modifier = Modifier.testTag("tab_shortcuts_chip")
                )
            }

            // Content List
            if (selectedTab == 0) {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 92.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (routines.isEmpty()) {
                        item {
                            EmptyStateCard(
                                title = "No routines yet",
                                subtitle = "Create a multi-step routine like \"Good Morning\" or \"Gym Mode\"."
                            )
                        }
                    } else {
                        items(routines, key = { it.id }) { routine ->
                            RoutineCard(
                                routine = routine,
                                onRun = { onRunRoutine(routine) },
                                onToggleEnabled = { enabled -> onToggleRoutineEnabled(routine.id, enabled) },
                                onDelete = { onDeleteRoutine(routine.id) }
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 92.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = DeepIndigoContainer.copy(alpha = 0.55f)),
                            border = BorderStroke(1.dp, NeuralIndigo.copy(alpha = 0.45f)),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Teach Friday your personal shorthand: when you say a custom phrase (like \"heading home\"), Friday instantly runs the mapped command (like \"navigate to home\").",
                                style = MaterialTheme.typography.bodySmall,
                                color = StarlightWhite,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }

                    if (shortcuts.isEmpty()) {
                        item {
                            EmptyStateCard(
                                title = "No custom voice shortcuts yet",
                                subtitle = "Tap + New Shortcut below to teach Friday your own quick phrases."
                            )
                        }
                    } else {
                        items(shortcuts, key = { it.id }) { shortcut ->
                            ShortcutCard(
                                shortcut = shortcut,
                                onTest = { onRunShortcutCommand(shortcut.mappedCommand) },
                                onDelete = { onDeleteShortcut(shortcut.id) }
                            )
                        }
                    }
                }
            }
        }

        // Bottom-End FAB
        ExtendedFloatingActionButton(
            onClick = {
                if (selectedTab == 0) showAddRoutineDialog = true else showAddShortcutDialog = true
            },
            containerColor = ElectricCyan,
            contentColor = ObsidianVoid,
            icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
            text = {
                Text(
                    text = if (selectedTab == 0) "New Routine" else "New Shortcut",
                    fontWeight = FontWeight.Bold
                )
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp)
                .testTag("add_routine_or_shortcut_fab")
        )
    }

    if (showAddRoutineDialog) {
        AddRoutineDialog(
            onDismiss = { showAddRoutineDialog = false },
            onSave = { name, phrase, triggerType, stepsRaw ->
                onSaveRoutine(name, phrase, triggerType, stepsRaw)
                showAddRoutineDialog = false
            }
        )
    }

    if (showAddShortcutDialog) {
        AddShortcutDialog(
            onDismiss = { showAddShortcutDialog = false },
            onSave = { spoken, mapped ->
                onSaveShortcut(spoken, mapped)
                showAddShortcutDialog = false
            }
        )
    }
}

@Composable
private fun RoutineCard(
    routine: RoutineEntity,
    onRun: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    val triggerType = runCatching { RoutineTriggerType.valueOf(routine.triggerType) }
        .getOrDefault(RoutineTriggerType.VOICE)

    val (badgeBg, badgeTint, badgeIcon, badgeText) = when (triggerType) {
        RoutineTriggerType.VOICE -> Quad(
            DeepCyanContainer,
            ElectricCyan,
            Icons.Rounded.RecordVoiceOver,
            "Say \"${routine.triggerPhrase}\""
        )
        RoutineTriggerType.CHARGING -> Quad(
            EmeraldContainer,
            EmeraldOk,
            Icons.Rounded.BatteryChargingFull,
            "On Charger Connected"
        )
        RoutineTriggerType.HEADPHONES -> Quad(
            DeepIndigoContainer,
            NeuralIndigo,
            Icons.Rounded.Headphones,
            "On Headphones Plugged In"
        )
        RoutineTriggerType.LOW_BATTERY -> Quad(
            AmberContainer,
            AmberWarn,
            Icons.Rounded.BatteryAlert,
            "On Low Battery (<20%)"
        )
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = DeepGlassSurface),
        border = BorderStroke(1.dp, if (routine.enabled) ElectricCyan.copy(alpha = 0.35f) else SubtleOutline),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = routine.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = StarlightWhite,
                        fontWeight = FontWeight.SemiBold
                    )
                    Surface(
                        color = badgeBg,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, badgeTint.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(badgeIcon, contentDescription = null, tint = badgeTint, modifier = Modifier.size(14.dp))
                            Text(badgeText, style = MaterialTheme.typography.labelSmall, color = badgeTint)
                        }
                    }
                }

                Switch(
                    checked = routine.enabled,
                    onCheckedChange = onToggleEnabled,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = ObsidianVoid,
                        checkedTrackColor = ElectricCyan
                    )
                )
            }

            // Steps preview
            Surface(
                color = ElevatedSlate.copy(alpha = 0.7f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    routine.steps.forEachIndexed { idx, step ->
                        Text(
                            text = "${idx + 1}. $step",
                            style = MaterialTheme.typography.bodySmall,
                            color = SilverMist
                        )
                    }
                }
            }

            // Actions row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onRun,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricCyan,
                        contentColor = ObsidianVoid
                    ),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("run_routine_${routine.id}")
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Run Now", fontWeight = FontWeight.Bold)
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("delete_routine_${routine.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(R.string.cd_delete),
                        tint = CoralAlert
                    )
                }
            }
        }
    }
}

@Composable
private fun ShortcutCard(
    shortcut: VoiceShortcutEntity,
    onTest: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = DeepGlassSurface),
        border = BorderStroke(1.dp, NeuralIndigo.copy(alpha = 0.4f)),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "When I say \"${shortcut.spokenPhrase}\"",
                    style = MaterialTheme.typography.titleSmall,
                    color = ElectricCyan
                )
                Text(
                    text = "→ ${shortcut.mappedCommand}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = StarlightWhite
                )
            }

            IconButton(onClick = onTest) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = "Test shortcut", tint = EmeraldOk)
            }
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Rounded.DeleteOutline,
                    contentDescription = stringResource(R.string.cd_delete),
                    tint = CoralAlert
                )
            }
        }
    }
}

@Composable
private fun EmptyStateCard(title: String, subtitle: String) {
    Card(
        colors = CardDefaults.cardColors(containerColor = DeepGlassSurface),
        border = BorderStroke(1.dp, SubtleOutline),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = StarlightWhite)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = SilverMist)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddRoutineDialog(
    onDismiss: () -> Unit,
    onSave: (String, String, RoutineTriggerType, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var triggerPhrase by remember { mutableStateOf("") }
    var triggerType by remember { mutableStateOf(RoutineTriggerType.VOICE) }
    var stepsRaw by remember { mutableStateOf("set volume to 60%\nplay lofi beats on spotify") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MidnightDeck,
        titleContentColor = StarlightWhite,
        textContentColor = StarlightWhite,
        title = { Text("Create Routine", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Routine Name (e.g., Gym Mode)") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElectricCyan,
                        unfocusedBorderColor = SubtleOutline
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Trigger", style = MaterialTheme.typography.labelMedium, color = ElectricCyan)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    RoutineTriggerType.entries.forEach { type ->
                        FilterChip(
                            selected = triggerType == type,
                            onClick = { triggerType = type },
                            label = { Text(type.label, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = DeepCyanContainer,
                                selectedLabelColor = ElectricCyan
                            )
                        )
                    }
                }

                if (triggerType == RoutineTriggerType.VOICE) {
                    OutlinedTextField(
                        value = triggerPhrase,
                        onValueChange = { triggerPhrase = it },
                        label = { Text("Voice Trigger Phrase (e.g., gym mode)") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ElectricCyan,
                            unfocusedBorderColor = SubtleOutline
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                OutlinedTextField(
                    value = stepsRaw,
                    onValueChange = { stepsRaw = it },
                    label = { Text("Steps (one command per line)") },
                    minLines = 3,
                    maxLines = 6,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElectricCyan,
                        unfocusedBorderColor = SubtleOutline
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank() && stepsRaw.isNotBlank()) {
                        onSave(name, triggerPhrase, triggerType, stepsRaw)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = ObsidianVoid)
            ) {
                Text("Save", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = SilverMist)
            }
        }
    )
}

@Composable
private fun AddShortcutDialog(
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var spoken by remember { mutableStateOf("") }
    var mapped by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MidnightDeck,
        titleContentColor = StarlightWhite,
        textContentColor = StarlightWhite,
        title = { Text("New Voice Shortcut", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = spoken,
                    onValueChange = { spoken = it },
                    label = { Text("When I say…") },
                    placeholder = { Text("heading home", color = SlateMuted) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElectricCyan,
                        unfocusedBorderColor = SubtleOutline
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = mapped,
                    onValueChange = { mapped = it },
                    label = { Text("Friday should do…") },
                    placeholder = { Text("navigate to home", color = SlateMuted) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElectricCyan,
                        unfocusedBorderColor = SubtleOutline
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (spoken.isNotBlank() && mapped.isNotBlank()) {
                        onSave(spoken, mapped)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = ObsidianVoid)
            ) {
                Text("Save", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = SilverMist)
            }
        }
    )
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
