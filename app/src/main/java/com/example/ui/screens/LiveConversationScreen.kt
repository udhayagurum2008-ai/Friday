package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.voice.FridayState
import com.example.ui.components.FridayOrb
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.CoralContainer
import com.example.ui.theme.DeepGlassSurface
import com.example.ui.theme.DeepIndigoContainer
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.IceCyan
import com.example.ui.theme.MidnightDeck
import com.example.ui.theme.NeuralIndigo
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SilverMist
import com.example.ui.theme.StarlightWhite
import com.example.ui.theme.SubtleOutline

@Composable
fun LiveConversationScreen(
    assistantState: FridayState,
    orbAmplitude: Float,
    liveTranscript: String,
    liveStreamingText: String,
    liveTurnCount: Int,
    isLiveMode: Boolean,
    hasMicPermission: Boolean,
    onStartLive: () -> Unit,
    onInterruptOrSpeak: () -> Unit,
    onStopLiveSilently: () -> Unit,
    onEndLiveAndExit: () -> Unit
) {
    var hasEnteredActiveSession by remember { mutableStateOf(false) }

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onStartLive()
    }

    LaunchedEffect(Unit) {
        if (hasMicPermission) {
            onStartLive()
        } else {
            micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LaunchedEffect(isLiveMode) {
        if (isLiveMode) {
            hasEnteredActiveSession = true
        } else if (hasEnteredActiveSession) {
            // User said "stop live" / "goodbye" via voice
            onEndLiveAndExit()
        }
    }

    BackHandler {
        onEndLiveAndExit()
    }

    DisposableEffect(Unit) {
        onDispose {
            onStopLiveSilently()
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "live_badge_pulse")
    val liveDotAlpha by pulseTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850),
            repeatMode = RepeatMode.Reverse
        ),
        label = "live_dot_alpha"
    )

    val replyScrollState = rememberScrollState()
    LaunchedEffect(liveStreamingText) {
        replyScrollState.animateScrollTo(replyScrollState.maxValue)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(ObsidianVoid, DeepIndigoContainer.copy(alpha = 0.55f), MidnightDeck, ObsidianVoid)
                )
            ),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 620.dp)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top Studio Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = DeepIndigoContainer,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, NeuralIndigo.copy(alpha = 0.65f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .alpha(liveDotAlpha)
                                .clip(CircleShape)
                                .background(ElectricCyan)
                        )
                        Text(
                            text = stringResource(R.string.live_studio_badge),
                            style = MaterialTheme.typography.labelMedium,
                            color = StarlightWhite,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = DeepGlassSurface,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, SubtleOutline)
                    ) {
                        Text(
                            text = "Turn $liveTurnCount",
                            style = MaterialTheme.typography.labelSmall,
                            color = SilverMist,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }

                    IconButton(
                        onClick = onEndLiveAndExit,
                        modifier = Modifier.testTag("live_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cd_end_live),
                            tint = SilverMist
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // Reactive Centerpiece Orb
            FridayOrb(
                state = assistantState,
                amplitude = orbAmplitude,
                onClick = {
                    if (!hasMicPermission) {
                        micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    } else if (!isLiveMode) {
                        onStartLive()
                    } else {
                        onInterruptOrSpeak()
                    }
                },
                size = 216.dp
            )

            Spacer(Modifier.height(10.dp))

            val stateTitle = when (assistantState) {
                FridayState.LISTENING_COMMAND -> "Listening to you…"
                FridayState.PROCESSING -> "Friday is thinking…"
                FridayState.SPEAKING -> "Speaking — tap to interrupt anytime"
                else -> "Tap the orb to continue speaking"
            }
            val stateColor = when (assistantState) {
                FridayState.LISTENING_COMMAND -> IceCyan
                FridayState.PROCESSING -> NeuralIndigo
                FridayState.SPEAKING -> EmeraldOk
                else -> SilverMist
            }

            Text(
                text = stateTitle,
                style = MaterialTheme.typography.titleMedium,
                color = stateColor,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(16.dp))

            // Real-Time Transcript + Streaming Gemini Reply Card
            Card(
                colors = CardDefaults.cardColors(containerColor = DeepGlassSurface.copy(alpha = 0.92f)),
                border = BorderStroke(1.dp, NeuralIndigo.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(18.dp)
                        .verticalScroll(replyScrollState),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AnimatedVisibility(visible = liveTranscript.isNotBlank()) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "YOU",
                                style = MaterialTheme.typography.labelSmall,
                                color = ElectricCyan
                            )
                            Text(
                                text = "\"$liveTranscript\"",
                                style = MaterialTheme.typography.bodyLarge,
                                color = StarlightWhite
                            )
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = NeuralIndigo,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "FRIDAY · REAL-TIME STREAM",
                                style = MaterialTheme.typography.labelSmall,
                                color = NeuralIndigo
                            )
                        }
                        Text(
                            text = liveStreamingText.ifBlank {
                                "Ask anything, brainstorm ideas, or practice an interview. Say \"stop live\" when you're done."
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (liveStreamingText.isBlank()) SilverMist else StarlightWhite,
                            modifier = Modifier.testTag("live_streaming_text")
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            // Bottom Studio Controls: Interrupt & Speak + End Live
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = {
                        if (!hasMicPermission) {
                            micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        } else if (!isLiveMode) {
                            onStartLive()
                        } else {
                            onInterruptOrSpeak()
                        }
                    },
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricCyan,
                        contentColor = ObsidianVoid
                    ),
                    modifier = Modifier
                        .weight(1.35f)
                        .height(56.dp)
                        .testTag("live_interrupt_button")
                ) {
                    Icon(Icons.Rounded.Mic, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (assistantState == FridayState.SPEAKING || assistantState == FridayState.PROCESSING) {
                            "Interrupt & Speak"
                        } else {
                            "Speak Now"
                        },
                        fontWeight = FontWeight.Bold
                    )
                }

                OutlinedButton(
                    onClick = onEndLiveAndExit,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, CoralAlert.copy(alpha = 0.75f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = CoralContainer.copy(alpha = 0.55f),
                        contentColor = CoralAlert
                    ),
                    modifier = Modifier
                        .weight(0.95f)
                        .height(56.dp)
                        .testTag("live_end_button")
                ) {
                    Icon(Icons.Rounded.CallEnd, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("End Live", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
