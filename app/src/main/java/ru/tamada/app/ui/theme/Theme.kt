package ru.tamada.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val FestiveDarkColors = darkColorScheme(
    primary = Color(0xFFFFB74D),       // Warm New Year gold
    onPrimary = Color(0xFF2B1700),
    secondary = Color(0xFF81C784),     // Pine green
    onSecondary = Color(0xFF00210B),
    tertiary = Color(0xFFEF5350),      // Holiday crimson
    background = Color(0xFF121418),
    surface = Color(0xFF1B1F26),
    surfaceVariant = Color(0xFF262C36),
    onBackground = Color(0xFFF2F4F8),
    onSurface = Color(0xFFF2F4F8)
)

@Composable
fun TamadaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = FestiveDarkColors,
        content = content
    )
}
