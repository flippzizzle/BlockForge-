package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val BlockForgeColorScheme =
  darkColorScheme(
    primary = ElectricBlue,
    onPrimary = TextPrimary,
    primaryContainer = ElectricBlueContainer,
    onPrimaryContainer = TextPrimary,
    secondary = VividPurple,
    onSecondary = TextPrimary,
    secondaryContainer = VividPurpleContainer,
    onSecondaryContainer = TextPrimary,
    tertiary = WarmAmber,
    onTertiary = StudioMidnight,
    background = StudioMidnight,
    onBackground = TextPrimary,
    surface = StudioSurface,
    onSurface = TextPrimary,
    surfaceVariant = StudioSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    outline = StudioBorder,
    error = CoralRed,
    onError = TextPrimary,
  )

@Composable
fun BlockForgeTheme(content: @Composable () -> Unit) {
  MaterialTheme(
    colorScheme = BlockForgeColorScheme,
    typography = Typography,
    content = content,
  )
}
