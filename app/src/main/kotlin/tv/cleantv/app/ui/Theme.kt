package tv.cleantv.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object CleanTvColors {
    val Background = Color(0xFF0E1117)
    val Surface = Color(0xFF171C24)
    val SurfaceElevated = Color(0xFF202632)
    val Accent = Color(0xFFE8A84C)
    val AccentDark = Color(0xFF2A2112)
    val TextPrimary = Color(0xFFF5F5F7)
    val TextSecondary = Color(0xFFA0A8B8)
    val Success = Color(0xFF34C759)
    val Danger = Color(0xFFFF5F57)
    val Outline = Color(0xFF2C3442)
}

private val CleanTvColorScheme = darkColorScheme(
    primary = CleanTvColors.Accent,
    onPrimary = Color(0xFF15120B),
    background = CleanTvColors.Background,
    onBackground = CleanTvColors.TextPrimary,
    surface = CleanTvColors.Surface,
    onSurface = CleanTvColors.TextPrimary,
    surfaceVariant = CleanTvColors.SurfaceElevated,
    onSurfaceVariant = CleanTvColors.TextSecondary,
    outline = CleanTvColors.Outline,
    error = CleanTvColors.Danger,
)

@Composable
fun CleanTvTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = CleanTvColorScheme,
        content = content,
    )
}
