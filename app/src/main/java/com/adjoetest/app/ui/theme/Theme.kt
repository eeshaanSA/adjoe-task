package com.adjoetest.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val FitStepColors = lightColorScheme(
    primary = Color(0xFF1B7F5C),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD3F1E4),
    onPrimaryContainer = Color(0xFF07271B),
    secondary = Color(0xFF4A635A),
    surface = Color(0xFFFBFDFA),
    surfaceVariant = Color(0xFFE9EFEB),
)

/** One light theme is enough for the demo. The UI is deliberately plain. */
@Composable
fun FitStepTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = FitStepColors, content = content)
}
