package tj.sipar.vpn.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import tj.sipar.vpn.data.ThemeMode

private val DarkScheme = darkColorScheme(
    primary = Mint,
    onPrimary = Ink950,
    primaryContainer = Color(0xFF0E3B33),
    onPrimaryContainer = Mint,
    secondary = Violet,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF2A2163),
    onSecondaryContainer = Ink100,
    tertiary = Amber,
    error = Rose,
    background = Ink900,
    onBackground = Ink50,
    surface = Ink900,
    onSurface = Ink50,
    surfaceVariant = Ink800,
    onSurfaceVariant = Ink300,
    surfaceContainerLowest = Ink950,
    surfaceContainerLow = Ink800,
    surfaceContainer = Ink800,
    surfaceContainerHigh = Ink700,
    surfaceContainerHighest = Ink600,
    outline = Ink600,
    outlineVariant = Ink700,
)

private val LightScheme = lightColorScheme(
    primary = MintDeep,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD3F8EA),
    onPrimaryContainer = Color(0xFF00382A),
    secondary = VioletDeep,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE6E0FF),
    onSecondaryContainer = Color(0xFF1C0F5C),
    tertiary = Color(0xFFC77D00),
    error = Color(0xFFD7264A),
    background = Ink50,
    onBackground = Ink900,
    surface = Ink50,
    onSurface = Ink900,
    surfaceVariant = Color.White,
    onSurfaceVariant = Ink400,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Ink100,
    surfaceContainerHighest = Ink200,
    outline = Ink200,
    outlineVariant = Ink100,
)

/** Colours that Material 3 has no slot for: the three connection states. */
@Immutable
data class StatusColors(
    val protected: Color,
    val connecting: Color,
    val unprotected: Color,
    val glow: Color,
)

val LocalStatusColors = staticCompositionLocalOf {
    StatusColors(Mint, Amber, Rose, Violet)
}

@Composable
fun SiparTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val status = if (dark) {
        StatusColors(Mint, Amber, Rose, Violet)
    } else {
        StatusColors(MintDeep, Color(0xFFE09400), Color(0xFFD7264A), VioletDeep)
    }
    CompositionLocalProvider(LocalStatusColors provides status) {
        MaterialTheme(
            colorScheme = if (dark) DarkScheme else LightScheme,
            typography = SiparTypography,
            shapes = SiparShapes,
            content = content,
        )
    }
}
