package sg.nasar.flow.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColorScheme = lightColorScheme(
    primary = GoldSolid,
    onPrimary = Color.White,
    primaryContainer = WarmCard,
    onPrimaryContainer = GoldText,
    secondary = GoldText,
    onSecondary = Color.White,
    secondaryContainer = WarmCard,
    onSecondaryContainer = Ink,
    tertiary = Terracotta,
    onTertiary = Color.White,
    background = Color.White,
    onBackground = Ink,
    surface = Color.White,
    onSurface = Ink,
    onSurfaceVariant = InkSoft,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFBF8F0),
    surfaceContainer = WarmCard,
    surfaceContainerHigh = Color(0xFFEFE6CE),
    surfaceContainerHighest = Color(0xFFE8DDBF),
    outlineVariant = Color(0xFFE2D9C0),
    error = Terracotta,
)

private val DarkColorScheme = darkColorScheme(
    primary = GoldOnDark,
    onPrimary = Ink,
    primaryContainer = GoldContainerDark,
    onPrimaryContainer = GoldOnDark,
    secondary = GoldOnDark,
    onSecondary = Ink,
    secondaryContainer = GoldContainerDark,
    onSecondaryContainer = GoldOnDark,
    tertiary = TerracottaOnDark,
    onTertiary = Ink,
    background = WarmBlack,
    onBackground = Color(0xFFF3EEE0),
    surface = WarmBlack,
    onSurface = Color(0xFFF3EEE0),
    onSurfaceVariant = SoftOnDark,
    surfaceContainerLowest = Color(0xFF0E0C08),
    surfaceContainerLow = Color(0xFF1A1812),
    surfaceContainer = WarmSurfaceDark,
    surfaceContainerHigh = WarmSurfaceDarkHigh,
    surfaceContainerHighest = Color(0xFF35301F),
    outlineVariant = Color(0xFF3A3526),
    error = TerracottaOnDark,
)

/**
 * Brand colours, not Material You wallpaper colours: dynamic colour was turned off on purpose so
 * the gold identity is the same on the Pixel and the Samsung.
 */
@Composable
fun NasarFlowTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
        typography = Typography,
        content = content
    )
}
