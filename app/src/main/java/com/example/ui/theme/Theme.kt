package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val StreamFlixColorScheme =
  darkColorScheme(
    primary = StreamFlixAccent,
    onPrimary = StreamFlixTextPrimary,
    background = StreamFlixBackground,
    onBackground = StreamFlixTextPrimary,
    surface = StreamFlixSurface,
    onSurface = StreamFlixTextPrimary,
    surfaceVariant = StreamFlixSurface,
    onSurfaceVariant = StreamFlixTextSecondary,
  )

@Composable
fun MyApplicationTheme(content: @Composable () -> Unit) {
  MaterialTheme(colorScheme = StreamFlixColorScheme, typography = Typography, content = content)
}
