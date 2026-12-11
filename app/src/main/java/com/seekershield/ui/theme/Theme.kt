package com.seekershield.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val SeekerDarkScheme = darkColorScheme(
    primary = SolGreen,
    onPrimary = Color(0xFF03150D),
    secondary = SolPurple,
    onSecondary = Color.White,
    tertiary = SolGreen,
    background = SolDeepBg,
    onBackground = SolText,
    surface = SolSurface,
    onSurface = SolText,
    surfaceVariant = SolSurfaceVariant,
    onSurfaceVariant = SolMuted,
    error = DangerRed,
    onError = Color.White,
)

@Composable
fun SeekershieldTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = SeekerDarkScheme,
        typography = Typography,
        content = content,
    )
}
