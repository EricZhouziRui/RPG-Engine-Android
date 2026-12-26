package com.rpgengine.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color

private val DarkColors = darkColorScheme(
    primary = Color(0xFF92AEFF), onPrimary = Ink,
    primaryContainer = Color(0xFF253556), onPrimaryContainer = Sky,
    secondary = Color(0xFFADC1FF), background = Color(0xFF151619),
    onBackground = Mist, surface = Color(0xFF1E2024), onSurface = Mist,
    surfaceVariant = Color(0xFF282B30), onSurfaceVariant = Color(0xFFABB0BC),
    outline = Color(0xFF454951), surfaceContainer = Color(0xFF25272C),
    surfaceContainerHigh = Color(0xFF2A2D33)
)

private val LightColors = lightColorScheme(
    primary = Blue, onPrimary = Paper, secondary = Blue,
    primaryContainer = Sky, onPrimaryContainer = Ink,
    background = Paper, onBackground = Ink, surface = Paper, onSurface = Ink,
    surfaceVariant = Mist, onSurfaceVariant = Muted, outline = Color(0xFFDDE1E9),
    surfaceContainer = Mist, surfaceContainerHigh = Paper
)

private val RpgShapes = Shapes(
    small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp), extraLarge = RoundedCornerShape(26.dp)
)

@Composable
fun RpgEngineTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = RpgTypography,
        shapes = RpgShapes,
        content = content
    )
}
