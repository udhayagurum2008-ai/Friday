package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.voice.FridayState
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.IceCyan
import com.example.ui.theme.NeuralIndigo
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.StarlightWhite
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun FridayOrb(
    state: FridayState,
    amplitude: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 216.dp
) {
    val primaryGlow by animateColorAsState(
        targetValue = when (state) {
            FridayState.LISTENING_COMMAND -> IceCyan
            FridayState.PROCESSING -> NeuralIndigo
            FridayState.SPEAKING -> EmeraldOk
            FridayState.AWAITING_CONFIRMATION -> AmberWarn
            FridayState.PAUSED_LOW_BATTERY,
            FridayState.PAUSED_IN_CALL,
            FridayState.PAUSED_MIC_BUSY -> AmberWarn.copy(alpha = 0.8f)
            FridayState.ERROR -> CoralAlert
            else -> ElectricCyan
        },
        animationSpec = tween(380),
        label = "orbPrimaryColor"
    )

    val secondaryGlow by animateColorAsState(
        targetValue = when (state) {
            FridayState.LISTENING_COMMAND -> ElectricCyan
            FridayState.PROCESSING -> ElectricCyan
            FridayState.SPEAKING -> ElectricCyan
            FridayState.AWAITING_CONFIRMATION -> ElectricCyan
            FridayState.ERROR -> NeuralIndigo
            else -> NeuralIndigo
        },
        animationSpec = tween(380),
        label = "orbSecondaryColor"
    )

    val smoothAmp by animateFloatAsState(
        targetValue = amplitude.coerceIn(0f, 1f),
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "orbAmplitude"
    )

    val infinite = rememberInfiniteTransition(label = "orbMotion")
    val slowRotation by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "slowRot"
    )
    val fastRotation by infinite.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5_200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "fastRot"
    )
    val breathe by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2_400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breathe"
    )

    val orbDescription = stringResource(R.string.cd_orb_activate)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .testTag("friday_orb_button")
            .semantics { contentDescription = orbDescription }
            .clickable(
                role = Role.Button,
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true, color = primaryGlow),
                onClick = onClick
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val maxRadius = minOf(this.size.width, this.size.height) / 2f

            val reactiveBoost = when (state) {
                FridayState.LISTENING_COMMAND -> smoothAmp * 0.14f
                FridayState.SPEAKING -> (0.04f + breathe * 0.06f)
                FridayState.PROCESSING -> 0.05f
                else -> breathe * 0.03f
            }

            // 1. Atmospheric outer radial bloom
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryGlow.copy(alpha = 0.28f + smoothAmp * 0.18f),
                        secondaryGlow.copy(alpha = 0.11f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = maxRadius
                ),
                radius = maxRadius,
                center = center
            )

            // 2. Outer HUD telemetry ring with orbital ticks
            val hudRadius = maxRadius * (0.80f + reactiveBoost * 0.35f)
            rotate(degrees = slowRotation, pivot = center) {
                val tickCount = 36
                for (i in 0 until tickCount) {
                    val angleRad = (i * (360.0 / tickCount)) * (PI / 180.0)
                    val isMajor = i % 6 == 0
                    val innerR = hudRadius - if (isMajor) 8.dp.toPx() else 3.5.dp.toPx()
                    val start = Offset(
                        center.x + (innerR * cos(angleRad)).toFloat(),
                        center.y + (innerR * sin(angleRad)).toFloat()
                    )
                    val end = Offset(
                        center.x + (hudRadius * cos(angleRad)).toFloat(),
                        center.y + (hudRadius * sin(angleRad)).toFloat()
                    )
                    drawLine(
                        color = if (isMajor) primaryGlow.copy(alpha = 0.65f) else secondaryGlow.copy(alpha = 0.25f),
                        start = start,
                        end = end,
                        strokeWidth = if (isMajor) 2.dp.toPx() else 1.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
            }

            // 3. Counter-rotating energy arcs
            val arcRadius = maxRadius * (0.68f + reactiveBoost * 0.5f)
            val arcTopLeft = Offset(center.x - arcRadius, center.y - arcRadius)
            val arcSize = Size(arcRadius * 2f, arcRadius * 2f)

            rotate(degrees = fastRotation, pivot = center) {
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            Color.Transparent,
                            primaryGlow.copy(alpha = 0.9f),
                            secondaryGlow.copy(alpha = 0.6f),
                            Color.Transparent
                        ),
                        center = center
                    ),
                    startAngle = 0f,
                    sweepAngle = 125f,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                )
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            Color.Transparent,
                            secondaryGlow.copy(alpha = 0.8f),
                            primaryGlow.copy(alpha = 0.5f),
                            Color.Transparent
                        ),
                        center = center
                    ),
                    startAngle = 180f,
                    sweepAngle = 110f,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // 4. Reactive acoustic pulse ring
            val waveRadius = maxRadius * (0.56f + reactiveBoost)
            drawCircle(
                color = primaryGlow.copy(alpha = 0.22f + smoothAmp * 0.35f),
                radius = waveRadius,
                center = center,
                style = Stroke(width = 2.dp.toPx())
            )

            // 5. Luminous obsidian-cyan inner core sphere
            val coreRadius = maxRadius * (0.46f + reactiveBoost * 0.35f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryGlow.copy(alpha = 0.92f),
                        secondaryGlow.copy(alpha = 0.72f),
                        ObsidianVoid.copy(alpha = 0.95f)
                    ),
                    center = Offset(center.x - coreRadius * 0.22f, center.y - coreRadius * 0.24f),
                    radius = coreRadius * 1.45f
                ),
                radius = coreRadius,
                center = center
            )

            // Crisp specular rim on core
            drawCircle(
                color = StarlightWhite.copy(alpha = 0.55f),
                radius = coreRadius,
                center = center,
                style = Stroke(width = 1.5.dp.toPx())
            )
        }

        val centerIcon = when (state) {
            FridayState.SPEAKING -> Icons.Rounded.Stop
            FridayState.LISTENING_COMMAND, FridayState.PROCESSING -> Icons.Rounded.GraphicEq
            FridayState.PAUSED_LOW_BATTERY,
            FridayState.PAUSED_IN_CALL,
            FridayState.PAUSED_MIC_BUSY -> Icons.Rounded.Pause
            else -> Icons.Rounded.Mic
        }

        Icon(
            imageVector = centerIcon,
            contentDescription = null,
            tint = StarlightWhite,
            modifier = Modifier.size(34.dp)
        )
    }
}
