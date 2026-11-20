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
import android.app.Activity
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val HermesColors = lightColorScheme(
    primary = Color(0xFF2563EB),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEFF6FF),
    onPrimaryContainer = Color(0xFF142236),
    secondary = Color(0xFF526179),
    secondaryContainer = Color(0xFFEFF6FF),
    onSecondaryContainer = Color(0xFF183C73),
    background = Color.White,
    onBackground = Color(0xFF142236),
    surface = Color.White,
    onSurface = Color(0xFF142236),
    surfaceVariant = Color(0xFFF5F7FB),
    onSurfaceVariant = Color(0xFF526179),
    surfaceContainer = Color(0xFFF5F7FB),
    surfaceContainerHigh = Color(0xFFF0F4FA),
    outline = Color(0xFF8291A6),
    outlineVariant = Color(0xFFE4EAF2)
)

private val HermesDarkColors = darkColorScheme(
    primary = Color(0xFFA9C7FF),
    onPrimary = Color(0xFF102D5D),
    primaryContainer = Color(0xFF223A60),
    onPrimaryContainer = Color(0xFFE0EAFF),
    background = Color(0xFF10141B),
    surface = Color(0xFF151A22),
    onBackground = Color(0xFFE5EAF1),
    onSurface = Color(0xFFE5EAF1),
    surfaceVariant = Color(0xFF252C37),
    onSurfaceVariant = Color(0xFFBCC6D5),
    surfaceContainer = Color(0xFF1C222D),
    outlineVariant = Color(0xFF384353)
)

enum class DisplayMode(val label: String) { SYSTEM("跟随系统"), LIGHT("浅色"), DARK("深色") }
enum class Skin(val label: String) { HERMES("Hermes"), GITHUB("GitHub"), SOLARIZED("Solarized") }

data class Appearance(val mode: DisplayMode, val skin: Skin, val chatSize: Int)

private val githubLight = HermesColors.copy(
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
    surfaceContainerHigh = Color(0xFFF6F6F6),
    outline = Color(0xFF656D76),
    outlineVariant = Color(0xFFD0D7DE)
)

private val githubDark = HermesDarkColors.copy(
    background = Color(0xFF0D1117),
    onBackground = Color(0xFFE6EDF3),
    surface = Color(0xFF0D1117),
    onSurface = Color(0xFFE6EDF3),
    surfaceVariant = Color(0xFF1A1E24),
    onSurfaceVariant = Color(0xFF7D8590),
    primary = Color(0xFF4F9E5E),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF0F2018),
    onPrimaryContainer = Color(0xFFE6EDF3),
    secondary = Color(0xFF4F9E5E),
    secondaryContainer = Color(0xFF1F382B),
    onSecondaryContainer = Color(0xFFE6EDF3),
    surfaceContainer = Color(0xFF010409),
    surfaceContainerHigh = Color(0xFF1A1E24),
    outline = Color(0xFF7D8590),
    outlineVariant = Color(0xFF30363D)
)

private val solarizedLight = HermesColors.copy(
    background = Color(0xFFFDF6E3),
    onBackground = Color(0xFF1F1F1F),
    surface = Color(0xFFFDF6E3),
    onSurface = Color(0xFF1F1F1F),
    surfaceVariant = Color(0xFFF4EDDB),
    onSurfaceVariant = Color(0xFF9CA8A6),
    primary = Color(0xFF675E34),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFC6BEA7),
    onPrimaryContainer = Color(0xFF1F1F1F),
    secondary = Color(0xFF675E34),
    secondaryContainer = Color(0xFFE8E1CB),
    onSecondaryContainer = Color(0xFF1F1F1F),
    surfaceContainer = Color(0xFFD3CBB7),
    surfaceContainerHigh = Color(0xFFF4EDDB),
    outline = Color(0xFF9CA8A6),
    outlineVariant = Color(0xFFDDD6C1)
)

private val solarizedDark = HermesDarkColors.copy(
    background = Color(0xFF002B36),
    onBackground = Color(0xFF839496),
    surface = Color(0xFF002B36),
    onSurface = Color(0xFF839496),
    surfaceVariant = Color(0xFF08313C),
    onSurfaceVariant = Color(0xFF586E75),
    primary = Color(0xFF6EA1C4),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF144050),
    onPrimaryContainer = Color(0xFF839496),
    secondary = Color(0xFF6EA1C4),
    secondaryContainer = Color(0xFF1F4C5E),
    onSecondaryContainer = Color(0xFF839496),
    surfaceContainer = Color(0xFF002B36),
    surfaceContainerHigh = Color(0xFF08313C),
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
            window.statusBarColor = colors.surface.toArgb()
            window.navigationBarColor = colors.surface.toArgb()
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
