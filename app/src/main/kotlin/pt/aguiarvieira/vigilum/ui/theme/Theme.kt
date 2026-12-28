package pt.aguiarvieira.vigilum.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/** How dark the app is; [Black] is dark with true-black surfaces (OLED). */
enum class ThemeMode { System, Light, Dark, Black }

/**
 * Material 3 Expressive theme with the wallpaper's dynamic colors (minSdk 31
 * always has them) and the expressive motion scheme.
 */
@Composable
fun VigilumTheme(mode: ThemeMode = ThemeMode.System, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val dark = when (mode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark, ThemeMode.Black -> true
    }
    var colors = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    if (mode == ThemeMode.Black) {
        colors = colors.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF0B0B0D),
        )
    }
    MaterialExpressiveTheme(
        colorScheme = colors,
        motionScheme = MotionScheme.expressive(),
        content = content,
    )
}
