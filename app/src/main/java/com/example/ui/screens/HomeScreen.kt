package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhonelinkRing
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.voice.FridayState
import com.example.core.voice.PendingConfirmationUi
import com.example.core.voice.WakeEngineStatus
import com.example.data.local.ChatMessageEntity
import com.example.data.local.FridaySettings
import com.example.data.local.MessageRole
import com.example.ui.components.FridayOrb
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.CoralContainer
import com.example.ui.theme.DeepCyanContainer
import com.example.ui.theme.DeepGlassSurface
import com.example.ui.theme.DeepIndigoContainer
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.IceCyan
import com.example.ui.theme.MidnightDeck
import com.example.ui.theme.NeuralIndigo
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SilverMist
import com.example.ui.theme.SlateMuted
import com.example.ui.theme.StarlightWhite
import com.example.ui.theme.SubtleOutline
import kotlinx.coroutines.delay
import java.util.Locale

private data class QuickActionChipItem(
    val label: String,
    val command: String,
    val icon: ImageVector
)

@Composable
fun HomeScreen(
    settings: FridaySettings,
    assistantState: FridayState,
    orbAmplitude: Float,
    liveTranscript: String,
    serviceRunning: Boolean,
    wakeEngineStatus: WakeEngineStatus,
    pendingConfirmation: PendingConfirmationUi?,
    recentMessages: List<ChatMessageEntity>,
    isTorchOn: Boolean,
    isPhoneRinging: Boolean,
    isOnline: Boolean,
    hasMicPermission: Boolean,
    onOrbTapped: () -> Unit,
    onToggleService: () -> Unit,
    onMicPermissionGranted: () -> Unit,
    onSubmitCommand: (String) -> Unit,
    onConfirmPending: () -> Unit,
    onCancelPending: () -> Unit,
    onClearTimer: () -> Unit,
    onStopPhoneRinging: () -> Unit,
    onOpenLiveMode: () -> Unit,
    onOpenRoutines: () -> Unit,
    onOpenVision: () -> Unit,
    onOpenThingsToSay: () -> Unit
) {
    var typedCommand by remember { mutableStateOf("") }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onMicPermissionGranted()
    }

    // Live countdown ticker when a timer is active
    LaunchedEffect(settings.activeTimerEndEpochMs) {
        if (settings.activeTimerEndEpochMs > System.currentTimeMillis()) {
            while (System.currentTimeMillis() < settings.activeTimerEndEpochMs) {
                nowMs = System.currentTimeMillis()
                delay(1000L)
            }
            nowMs = System.currentTimeMillis()
            onClearTimer()
        }
    }

    val quickChips = remember(isTorchOn) {
        listOf(
            QuickActionChipItem("Good Morning", "good morning", Icons.Rounded.AutoAwesome),
            QuickActionChipItem("Pomodoro", "start pomodoro", Icons.Rounded.School),
            QuickActionChipItem("Find Phone", "find my phone", Icons.Rounded.PhonelinkRing),
            QuickActionChipItem("Weather", "what is the weather", Icons.Rounded.WbSunny),
            QuickActionChipItem("My Day", "what's my day", Icons.Rounded.CalendarToday),
            QuickActionChipItem("Scan QR", "scan qr code", Icons.Rounded.QrCodeScanner),
            QuickActionChipItem("Read Text", "read this text", Icons.Rounded.DocumentScanner),
            QuickActionChipItem("Now Playing", "what song is this", Icons.Rounded.MusicNote),
            QuickActionChipItem("Notifications", "read my notifications", Icons.Rounded.NotificationsActive),
            QuickActionChipItem(
                label = if (isTorchOn) "Flashlight Off" else "Flashlight On",
                command = if (isTorchOn) "turn off flashlight" else "turn on flashlight",
                icon = if (isTorchOn) Icons.Rounded.FlashlightOff else Icons.Rounded.FlashlightOn
            ),
            QuickActionChipItem("5m Timer", "set a timer for 5 minutes", Icons.Rounded.Timer),
            QuickActionChipItem("Battery", "check battery level", Icons.Rounded.BatteryChargingFull),
            QuickActionChipItem("Vol 50%", "set volume to 50%", Icons.AutoMirrored.Rounded.VolumeUp),
            QuickActionChipItem("Time", "what time is it", Icons.Rounded.Schedule)
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(ObsidianVoid, MidnightDeck, ObsidianVoid)
                )
            ),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 620.dp)
        ) {
            // Top Futuristic HUD Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.friday_wordmark),
                        style = MaterialTheme.typography.titleLarge,
                        color = StarlightWhite,
                        letterSpacing = MaterialTheme.typography.labelMedium.letterSpacing
                    )
                    Text(
                        text = "Hi ${settings.userName} · ${if (isOnline) "Gemini + Offline" else "Offline Mode"} · ${wakeEngineStatus.activeEngineName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = SilverMist,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // 24/7 Service status toggle pill
                    Surface(
                        color = if (serviceRunning) EmeraldContainer else DeepGlassSurface,
                        shape = CircleShape,
                        border = BorderStroke(
                            1.dp,
                            if (serviceRunning) EmeraldOk.copy(alpha = 0.6f) else SubtleOutline
                        ),
                        modifier = Modifier
                            .clip(CircleShape)
                            .testTag("toggle_listener_pill")
                            .clickable {
                                if (!serviceRunning && !hasMicPermission) {
                                    micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                } else {
                                    onToggleService()
                                }
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (serviceRunning) EmeraldOk else SlateMuted)
                            )
                            Text(
                                text = if (serviceRunning) "24/7 ON" else "STANDBY",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (serviceRunning) EmeraldOk else SilverMist
                            )
                        }
                    }

                    IconButton(
                        onClick = onOpenThingsToSay,
                        modifier = Modifier.testTag("things_to_say_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                            contentDescription = stringResource(R.string.cd_things_to_say),
                            tint = ElectricCyan
                        )
                    }
                }
            }

            // Studio Action Strip: LIVE Voice, Routines, Camera Vision
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    color = DeepIndigoContainer,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, NeuralIndigo.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .testTag("open_live_mode_pill")
                        .clickable { onOpenLiveMode() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = stringResource(R.string.cd_open_live),
                            tint = NeuralIndigo,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "LIVE",
                            style = MaterialTheme.typography.labelMedium,
                            color = StarlightWhite,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Surface(
                    color = DeepGlassSurface,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .testTag("open_routines_pill")
                        .clickable { onOpenRoutines() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = stringResource(R.string.cd_open_routines),
                            tint = ElectricCyan,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Routines",
                            style = MaterialTheme.typography.labelMedium,
                            color = StarlightWhite
                        )
                    }
                }

                Surface(
                    color = DeepGlassSurface,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .testTag("open_vision_button")
                        .clickable { onOpenVision() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CameraAlt,
                            contentDescription = stringResource(R.string.cd_open_vision),
                            tint = ElectricCyan,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Vision",
                            style = MaterialTheme.typography.labelMedium,
                            color = StarlightWhite
                        )
                    }
                }
            }

            // Find My Phone active beacon banner
            AnimatedVisibility(visible = isPhoneRinging) {
                Surface(
                    color = CoralContainer,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, CoralAlert.copy(alpha = 0.8f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 6.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.PhonelinkRing, contentDescription = null, tint = CoralAlert)
                            Text(
                                text = "Find My Phone beacon active",
                                style = MaterialTheme.typography.labelLarge,
                                color = StarlightWhite
                            )
                        }
                        Button(
                            onClick = onStopPhoneRinging,
                            colors = ButtonDefaults.buttonColors(containerColor = CoralAlert, contentColor = ObsidianVoid),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("stop_find_phone_button")
                        ) {
                            Text("Stop", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Active countdown pill if timer is running
            val remainingSec = ((settings.activeTimerEndEpochMs - nowMs) / 1000L).coerceAtLeast(0L)
            AnimatedVisibility(visible = remainingSec > 0L) {
                Surface(
                    color = DeepCyanContainer,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Timer, contentDescription = null, tint = IceCyan, modifier = Modifier.size(18.dp))
                            Text(
                                text = "${settings.activeTimerLabel.ifBlank { "Timer" }} · ${formatCountdown(remainingSec)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = IceCyan
                            )
                        }
                        IconButton(
                            onClick = onClearTimer,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Dismiss timer", tint = SilverMist, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // Centerpiece Reactive Orb + Status + Live Transcript
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                FridayOrb(
                    state = assistantState,
                    amplitude = orbAmplitude,
                    onClick = {
                        if (!hasMicPermission) {
                            micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        } else {
                            onOrbTapped()
                        }
                    },
                    size = 188.dp
                )

                val statusText = when (assistantState) {
                    FridayState.STANDBY_WAKE -> "Say \"${settings.primaryWakePhrase}\" or tap orb"
                    else -> assistantState.displayLabel
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelMedium,
                    color = when (assistantState) {
                        FridayState.LISTENING_COMMAND -> IceCyan
                        FridayState.SPEAKING -> EmeraldOk
                        FridayState.AWAITING_CONFIRMATION -> AmberWarn
                        FridayState.ERROR -> CoralAlert
                        else -> SilverMist
                    },
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 24.dp)
                )

                AnimatedVisibility(visible = liveTranscript.isNotBlank()) {
                    Text(
                        text = "\"$liveTranscript\"",
                        style = MaterialTheme.typography.titleMedium,
                        color = StarlightWhite,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 28.dp, vertical = 4.dp)
                    )
                }
            }

            // Confirmation Card (Calls / Typo Recovery)
            AnimatedVisibility(
                visible = pendingConfirmation != null,
                enter = fadeIn() + slideInVertically(),
                exit = fadeOut()
            ) {
                pendingConfirmation?.let { pending ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = AmberContainer),
                        border = BorderStroke(1.dp, AmberWarn.copy(alpha = 0.7f)),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .testTag("confirmation_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(pending.title, style = MaterialTheme.typography.titleMedium, color = AmberWarn)
                            Text(pending.detail, style = MaterialTheme.typography.bodyMedium, color = StarlightWhite)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = onConfirmPending,
                                    colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = ObsidianVoid),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("confirm_yes_button")
                                ) {
                                    Text(pending.confirmLabel, fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = onCancelPending,
                                    border = BorderStroke(1.dp, SilverMist),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("confirm_cancel_button")
                                ) {
                                    Text(pending.cancelLabel, color = StarlightWhite)
                                }
                            }
                        }
                    }
                }
            }

            // Quick Action Chips
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(quickChips) { chip ->
                    Surface(
                        color = DeepGlassSurface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, SubtleOutline),
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .testTag("quick_chip_${chip.label.lowercase().replace(" ", "_")}")
                            .clickable { onSubmitCommand(chip.command) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(chip.icon, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(16.dp))
                            Text(chip.label, style = MaterialTheme.typography.labelLarge, color = StarlightWhite)
                        }
                    }
                }
            }

            // Chat-Style Recent Conversation Feed
            val chronological = remember(recentMessages) { recentMessages.reversed() }
            if (chronological.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "Ready for your command, ${settings.userName}.",
                            style = MaterialTheme.typography.titleMedium,
                            color = StarlightWhite,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Tap the orb, say \"${settings.primaryWakePhrase}\", or type below.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SilverMist,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    reverseLayout = true
                ) {
                    items(recentMessages, key = { it.id }) { msg ->
                        ChatBubbleItem(msg)
                    }
                }
            }

            // Typing Mode Command Input Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = typedCommand,
                    onValueChange = { typedCommand = it },
                    placeholder = {
                        Text(
                            stringResource(R.string.input_type_command_placeholder),
                            color = SlateMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(22.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElectricCyan,
                        unfocusedBorderColor = SubtleOutline,
                        focusedContainerColor = DeepGlassSurface,
                        unfocusedContainerColor = DeepGlassSurface,
                        focusedTextColor = StarlightWhite,
                        unfocusedTextColor = StarlightWhite
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (typedCommand.isNotBlank()) {
                                onSubmitCommand(typedCommand)
                                typedCommand = ""
                            }
                        }
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("typed_command_input")
                )

                FilledIconButton(
                    onClick = {
                        if (typedCommand.isNotBlank()) {
                            onSubmitCommand(typedCommand)
                            typedCommand = ""
                        }
                    },
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = ElectricCyan,
                        contentColor = ObsidianVoid
                    ),
                    modifier = Modifier
                        .size(50.dp)
                        .testTag("send_command_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = stringResource(R.string.cd_send_command)
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatBubbleItem(msg: ChatMessageEntity) {
    val isUser = msg.role == MessageRole.USER.name
    val isGemini = !isUser && msg.source == "GEMINI"
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            color = when {
                isUser -> DeepCyanContainer
                msg.isError -> CoralAlert.copy(alpha = 0.14f)
                else -> ElevatedSlate
            },
            border = BorderStroke(
                1.dp,
                when {
                    isUser -> ElectricCyan.copy(alpha = 0.45f)
                    msg.isError -> CoralAlert.copy(alpha = 0.5f)
                    isGemini -> NeuralIndigo.copy(alpha = 0.55f)
                    else -> SubtleOutline
                }
            ),
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (isUser) 18.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 18.dp
            ),
            modifier = Modifier.widthIn(max = 310.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = msg.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = StarlightWhite
                )
                if (!isUser && !msg.commandId.isNullOrBlank()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${msg.source} · ${msg.commandId}",
                            style = MaterialTheme.typography.labelSmall,
                            color = when {
                                msg.isError -> CoralAlert
                                isGemini -> NeuralIndigo
                                else -> ElectricCyan.copy(alpha = 0.8f)
                            }
                        )
                    }
                }
            }
        }
    }
}

private fun formatCountdown(totalSec: Long): String {
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) {
        String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.US, "%02d:%02d", m, s)
    }
}
