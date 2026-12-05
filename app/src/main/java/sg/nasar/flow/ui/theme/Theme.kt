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
    primaryContainer = GoldSoftLight,
    onPrimaryContainer = GoldTextLight,
    secondary = GoldTextLight,
    onSecondary = Color.White,
    secondaryContainer = GoldSoftLight,
    onSecondaryContainer = GoldTextLight,
    tertiary = Terracotta,
    onTertiary = Color.White,
    background = LightPage,
    onBackground = Ink,
    surface = LightPage,
    onSurface = Ink,
    onSurfaceVariant = InkSoft,
    surfaceContainerLowest = LightCard,
    surfaceContainerLow = LightCard,
    surfaceContainer = LightCard,
    surfaceContainerHigh = Color(0xFFE9E9EE),
    surfaceContainerHighest = Color(0xFFE3E3E8),
    outlineVariant = LightSeparator,
    error = Terracotta,
)

private val DarkColorScheme = darkColorScheme(
    primary = GoldSolid,
    onPrimary = Color.White,
    primaryContainer = GoldSoftDark,
    onPrimaryContainer = GoldTextDark,
    secondary = GoldTextDark,
    onSecondary = Ink,
    secondaryContainer = GoldSoftDark,
    onSecondaryContainer = GoldTextDark,
    tertiary = TerracottaOnDark,
    onTertiary = Ink,
    background = DarkPage,
    onBackground = DarkLabel,
    surface = DarkPage,
    onSurface = DarkLabel,
    onSurfaceVariant = DarkLabel2,
    surfaceContainerLowest = DarkPage,
    surfaceContainerLow = DarkCard,
    surfaceContainer = DarkCard,
    surfaceContainerHigh = DarkCardHigh,
    surfaceContainerHighest = Color(0xFF3A3A3C),
    outlineVariant = DarkSeparator,
    error = TerracottaOnDark,
)

/** Brand colours, not Material You wallpaper colours: same look on every phone. */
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
