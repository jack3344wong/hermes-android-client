package com.personalhub.hermesclient.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.WindowCompat
import android.graphics.drawable.ColorDrawable
import android.app.Activity
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val HermesColors = lightColorScheme(
    primary = Color(0xFF595510),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEAE5AF),
    onPrimaryContainer = Color(0xFF2D2B0B),
    secondary = Color(0xFF605C42),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFECE6D2),
    onSecondaryContainer = Color(0xFF363322),
    background = Color(0xFFFAF6E9),
    onBackground = Color(0xFF252219),
    surface = Color(0xFFFAF6E9),
    onSurface = Color(0xFF252219),
    surfaceVariant = Color(0xFFEDE7D6),
    onSurfaceVariant = Color(0xFF605A4A),
    surfaceContainerLowest = Color(0xFFFFFCF3),
    surfaceContainerLow = Color(0xFFF7F2E3),
    surfaceContainer = Color(0xFFF2EDDD),
    surfaceContainerHigh = Color(0xFFEDE7D6),
    surfaceContainerHighest = Color(0xFFE7E1CF),
    surfaceTint = Color(0xFF595510),
    outline = Color(0xFF807865),
    outlineVariant = Color(0xFFDAD2BD)
)

private val HermesDarkColors = darkColorScheme(
    primary = Color(0xFFD6CD7E),
    onPrimary = Color(0xFF302C06),
    primaryContainer = Color(0xFF464216),
    onPrimaryContainer = Color(0xFFF3E8A6),
    secondary = Color(0xFFCBC3A9),
    onSecondary = Color(0xFF33301F),
    secondaryContainer = Color(0xFF3F3A2B),
    onSecondaryContainer = Color(0xFFE6DFC7),
    background = Color(0xFF201E18),
    onBackground = Color(0xFFF0E9D8),
    surface = Color(0xFF201E18),
    onSurface = Color(0xFFF0E9D8),
    surfaceVariant = Color(0xFF39362C),
    onSurfaceVariant = Color(0xFFC8BFA9),
    surfaceContainerLowest = Color(0xFF191711),
    surfaceContainerLow = Color(0xFF24221B),
    surfaceContainer = Color(0xFF2B281F),
    surfaceContainerHigh = Color(0xFF332F25),
    surfaceContainerHighest = Color(0xFF3B372C),
    surfaceTint = Color(0xFFD6CD7E),
    outline = Color(0xFF9B9380),
    outlineVariant = Color(0xFF4A4437)
)

enum class DisplayMode(val label: String) { SYSTEM("跟随系统"), LIGHT("浅色"), DARK("深色") }
enum class Skin(val label: String) { HERMES("Hermes"), GITHUB("GitHub"), SOLARIZED("Solarized") }

data class Appearance(val mode: DisplayMode, val skin: Skin, val chatSize: Int)

private val githubLight = lightColorScheme(
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF1F2328),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1F2328),
    surfaceVariant = Color(0xFFF6F6F6),
    onSurfaceVariant = Color(0xFF656D76),
    primary = Color(0xFF196D31),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDBE7E2),
    onPrimaryContainer = Color(0xFF1F2328),
    secondary = Color(0xFF196D31),
    secondaryContainer = Color(0xFFDFEBE2),
    onSecondaryContainer = Color(0xFF1F2328),
    surfaceContainer = Color(0xFFF6F8FA),
    surfaceContainerLow = Color(0xFFF6F8FA),
    surfaceContainerHigh = Color(0xFFF6F6F6),
    surfaceTint = Color(0xFF196D31),
    outline = Color(0xFF656D76),
    outlineVariant = Color(0xFFD0D7DE)
)

private val githubDark = darkColorScheme(
    background = Color(0xFF0D1117),
    onBackground = Color(0xFFE6EDF3),
    surface = Color(0xFF0D1117),
    onSurface = Color(0xFFE6EDF3),
    surfaceVariant = Color(0xFF1A1E24),
    onSurfaceVariant = Color(0xFF9CA5AF),
    primary = Color(0xFF4F9E5E),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF0F2018),
    onPrimaryContainer = Color(0xFFE6EDF3),
    secondary = Color(0xFF4F9E5E),
    secondaryContainer = Color(0xFF1F382B),
    onSecondaryContainer = Color(0xFFE6EDF3),
    surfaceContainer = Color(0xFF010409),
    surfaceContainerLow = Color(0xFF161B22),
    surfaceContainerHigh = Color(0xFF1A1E24),
    surfaceTint = Color(0xFF4F9E5E),
    outline = Color(0xFF7D8590),
    outlineVariant = Color(0xFF30363D)
)

private val solarizedLight = lightColorScheme(
    background = Color(0xFFFDF6E3),
    onBackground = Color(0xFF1F1F1F),
    surface = Color(0xFFFDF6E3),
    onSurface = Color(0xFF1F1F1F),
    surfaceVariant = Color(0xFFF4EDDB),
    onSurfaceVariant = Color(0xFF5B625B),
    primary = Color(0xFF675E34),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFC6BEA7),
    onPrimaryContainer = Color(0xFF1F1F1F),
    secondary = Color(0xFF675E34),
    secondaryContainer = Color(0xFFE8E1CB),
    onSecondaryContainer = Color(0xFF1F1F1F),
    surfaceContainer = Color(0xFFD3CBB7),
    surfaceContainerLow = Color(0xFFF4EDDB),
    surfaceContainerHigh = Color(0xFFF4EDDB),
    surfaceTint = Color(0xFF675E34),
    outline = Color(0xFF9CA8A6),
    outlineVariant = Color(0xFFDDD6C1)
)

private val solarizedDark = darkColorScheme(
    background = Color(0xFF002B36),
    onBackground = Color(0xFF839496),
    surface = Color(0xFF002B36),
    onSurface = Color(0xFF839496),
    surfaceVariant = Color(0xFF08313C),
    onSurfaceVariant = Color(0xFFA2B5B7),
    primary = Color(0xFF6EA1C4),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF144050),
    onPrimaryContainer = Color(0xFF839496),
    secondary = Color(0xFF6EA1C4),
    secondaryContainer = Color(0xFF1F4C5E),
    onSecondaryContainer = Color(0xFF839496),
    surfaceContainer = Color(0xFF002B36),
    surfaceContainerLow = Color(0xFF073642),
    surfaceContainerHigh = Color(0xFF08313C),
    surfaceTint = Color(0xFF6EA1C4),
    outline = Color(0xFF586E75),
    outlineVariant = Color(0xFF234751)
)

fun Skin.colors(dark: Boolean): ColorScheme = when (this) {
    Skin.HERMES -> if (dark) HermesDarkColors else HermesColors
    Skin.GITHUB -> if (dark) githubDark else githubLight
    Skin.SOLARIZED -> if (dark) solarizedDark else solarizedLight
}

@Composable
fun Appearance.isDark() = when (mode) {
    DisplayMode.SYSTEM -> isSystemInDarkTheme()
    DisplayMode.LIGHT -> false
    DisplayMode.DARK -> true
}

@Composable
fun HermesTheme(appearance: Appearance, content: @Composable () -> Unit) {
    val dark = appearance.isDark()
    val colors = appearance.skin.colors(dark)
    val view = LocalView.current
    SideEffect {
        val window = (view.context as? Activity)?.window
        if (window != null) {
            window.setBackgroundDrawable(ColorDrawable(colors.background.toArgb()))
            window.statusBarColor = colors.background.toArgb()
            window.navigationBarColor = colors.background.toArgb()
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    MaterialTheme(
        colorScheme = colors,
        shapes = Shapes(
            small = RoundedCornerShape(8.dp),
            medium = RoundedCornerShape(14.dp),
            large = RoundedCornerShape(20.dp)
        ),
        content = content
    )
}
