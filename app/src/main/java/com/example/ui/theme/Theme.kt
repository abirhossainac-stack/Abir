package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val CharterLightColorScheme =
  lightColorScheme(
    primary = CharterNavy,
    onPrimary = CharterParchment,
    primaryContainer = CharterNavyContainer,
    onPrimaryContainer = CharterNavy,
    secondary = CharterForest,
    onSecondary = CharterPaperWhite,
    secondaryContainer = CharterForestContainer,
    onSecondaryContainer = CharterForest,
    tertiary = CharterBrassDark,
    onTertiary = CharterPaperWhite,
    background = CharterParchment,
    onBackground = CharterInk,
    surface = CharterPaperWhite,
    onSurface = CharterInk,
    surfaceVariant = CharterSurfaceSand,
    onSurfaceVariant = CharterMuted,
    outline = CharterBrass,
    outlineVariant = CharterOutlineVariant,
    error = CharterError,
    onError = CharterParchment,
    errorContainer = CharterErrorContainer,
    onErrorContainer = CharterError,
  )

@Composable
fun MyApplicationTheme(content: @Composable () -> Unit) {
  MaterialTheme(colorScheme = CharterLightColorScheme, typography = Typography, content = content)
}
