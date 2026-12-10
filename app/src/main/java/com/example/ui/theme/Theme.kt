package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val AetherLightColorScheme = lightColorScheme(
    primary = AccentTeal,
    onPrimary = Color.White,
    primaryContainer = AccentTealTint,
    onPrimaryContainer = AccentTeal,
    secondary = InkSecondary,
    onSecondary = Color.White,
    secondaryContainer = MutedSurface,
    onSecondaryContainer = InkPrimary,
    tertiary = StatusGreen,
    onTertiary = Color.White,
    error = StatusRed,
    onError = Color.White,
    background = CanvasBg,
    onBackground = InkPrimary,
    surface = CardSurface,
    onSurface = InkPrimary,
    surfaceVariant = MutedSurface,
    onSurfaceVariant = InkSecondary,
    outline = HairlineBorder,
    outlineVariant = HairlineBorderStrong
)

val AetherShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun AetherTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = AetherLightColorScheme,
        typography = AetherTypography,
        shapes = AetherShapes,
        content = content
    )
}
