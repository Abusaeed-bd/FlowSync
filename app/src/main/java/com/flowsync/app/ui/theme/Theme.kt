package com.flowsync.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// One brand color, everything else neutral.
val BrandBlue = Color(0xFF3B5BFD)

private val LightColors = lightColorScheme(
    primary = BrandBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE3E8FF),
    onPrimaryContainer = Color(0xFF0B1B6B),
    secondary = Color(0xFF5B6275),
    background = Color(0xFFF6F7FB),
    onBackground = Color(0xFF15171C),
    surface = Color(0xFFF6F7FB),
    onSurface = Color(0xFF15171C),
    surfaceVariant = Color(0xFFE6E8F0),
    onSurfaceVariant = Color(0xFF5B6275),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFEEF0F6),
    outlineVariant = Color(0xFFDCDFE8),
    error = Color(0xFFC62828),
    errorContainer = Color(0xFFFDE7E7),
    onErrorContainer = Color(0xFF7A1010),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFAFC0FF),
    onPrimary = Color(0xFF0B1B6B),
    primaryContainer = Color(0xFF2A44C9),
    onPrimaryContainer = Color(0xFFE3E8FF),
    secondary = Color(0xFFB4BACB),
    background = Color(0xFF0F1115),
    onBackground = Color(0xFFE6E8EF),
    surface = Color(0xFF0F1115),
    onSurface = Color(0xFFE6E8EF),
    surfaceVariant = Color(0xFF2A2E38),
    onSurfaceVariant = Color(0xFFA9AFBF),
    surfaceContainerLow = Color(0xFF181B21),
    surfaceContainer = Color(0xFF1E2129),
    outlineVariant = Color(0xFF2E323C),
    error = Color(0xFFFF8A80),
    errorContainer = Color(0xFF5C1414),
    onErrorContainer = Color(0xFFFFDAD6),
)

private val FlowShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
)

@Composable
fun FlowSyncTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        shapes = FlowShapes,
        content = content,
    )
}
