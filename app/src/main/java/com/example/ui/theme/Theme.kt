package com.example.ui.theme

import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val AnimeLegendsDarkColorScheme = darkColorScheme(
    primary = SolarCrimson,
    onPrimary = TextPrimary,
    primaryContainer = SolarCrimsonContainer,
    onPrimaryContainer = TextPrimary,
    secondary = CyberCyan,
    onSecondary = ObsidianVoid,
    secondaryContainer = CyberCyanContainer,
    onSecondaryContainer = CyberCyan,
    tertiary = ImperialGold,
    onTertiary = ObsidianVoid,
    tertiaryContainer = ImperialGoldContainer,
    onTertiaryContainer = ImperialGold,
    background = ObsidianVoid,
    onBackground = TextPrimary,
    surface = ObsidianSurface,
    onSurface = TextPrimary,
    surfaceVariant = ObsidianCard,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = ObsidianVoid,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianCard,
    surfaceContainerHigh = ObsidianElevated,
    surfaceContainerHighest = ObsidianBorder,
    outline = ObsidianBorder,
    outlineVariant = ObsidianBorderBright,
    error = SolarCrimson,
    onError = TextPrimary,
)

val AnimeLegendsShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = CutCornerShape(topStart = 18.dp, bottomEnd = 18.dp),
)

@Composable
fun AnimeLegendsTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = AnimeLegendsDarkColorScheme,
        typography = AnimeLegendsTypography,
        shapes = AnimeLegendsShapes,
        content = content,
    )
}
