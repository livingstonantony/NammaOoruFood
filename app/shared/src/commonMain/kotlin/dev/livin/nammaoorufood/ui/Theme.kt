package dev.livin.nammaoorufood.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightScheme = lightColorScheme(
    primary = Color(0xFF1B5E20),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD7EBD8),
    onPrimaryContainer = Color(0xFF0B2E0E),
    secondary = Color(0xFFE67E22),
    onSecondary = Color.White,
    background = Color(0xFFFFFBF5),
    surface = Color(0xFFFFFBF5),
    onBackground = Color(0xFF1C1B17),
    onSurface = Color(0xFF1C1B17),
    error = Color(0xFFB3261E),
)

@Composable
fun NammaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColorScheme: ColorScheme? = null,
    content: @Composable () -> Unit,
) {
    val colorScheme = dynamicColorScheme ?: if (darkTheme) DarkScheme else LightScheme
    MaterialTheme(colorScheme = colorScheme, content = content)
}

private val DarkScheme = darkColorScheme(
    primary = Color(0xFFA5D6A7),
    onPrimary = Color(0xFF00390A),
    primaryContainer = Color(0xFF0B530E),
    onPrimaryContainer = Color(0xFFD7EBD8),
    secondary = Color(0xFFFFB77A),
    onSecondary = Color(0xFF4A2800),
    background = Color(0xFF14140F),
    surface = Color(0xFF14140F),
    onBackground = Color(0xFFE5E2D9),
    onSurface = Color(0xFFE5E2D9),
    error = Color(0xFFF2B8B5),
)
