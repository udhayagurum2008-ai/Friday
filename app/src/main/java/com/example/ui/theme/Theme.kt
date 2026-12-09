package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val FridayDarkColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = ObsidianVoid,
    primaryContainer = DeepCyanContainer,
    onPrimaryContainer = IceCyan,
    secondary = NeuralIndigo,
    onSecondary = ObsidianVoid,
    secondaryContainer = DeepIndigoContainer,
    onSecondaryContainer = StarlightWhite,
    tertiary = EmeraldOk,
    onTertiary = ObsidianVoid,
    tertiaryContainer = EmeraldContainer,
    onTertiaryContainer = EmeraldOk,
    background = ObsidianVoid,
    onBackground = StarlightWhite,
    surface = MidnightDeck,
    onSurface = StarlightWhite,
    surfaceVariant = DeepGlassSurface,
    onSurfaceVariant = SilverMist,
    surfaceContainer = DeepGlassSurface,
    surfaceContainerHigh = ElevatedSlate,
    surfaceContainerLowest = ObsidianVoid,
    outline = SubtleOutline,
    outlineVariant = SubtleOutline.copy(alpha = 0.55f),
    error = CoralAlert,
    onError = ObsidianVoid,
    errorContainer = CoralContainer,
    onErrorContainer = CoralAlert
)

val FridayShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun FridayTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = FridayDarkColorScheme,
        typography = FridayTypography,
        shapes = FridayShapes,
        content = content
    )
}
