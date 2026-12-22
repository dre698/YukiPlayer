package com.dre698.yuki.player.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dre698.yuki.player.yuki
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme
import com.materialkolor.dynamiccolor.ColorSpec

/** The palette style stored in the settings; TonalSpot when the name is unknown. */
internal fun themeStyleOf(name: String): PaletteStyle = PaletteStyle.entries.firstOrNull { it.name == name } ?: PaletteStyle.TonalSpot

internal fun ColorScheme.pureBlack(): ColorScheme = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceDim = Color.Black,
    surfaceContainerLowest = Color.Black,
)

internal val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(40.dp),
)

/** Whether the app is dark: the theme setting, or the system when that is on "system". */
@Composable
fun appDarkTheme(): Boolean {
    val mode by LocalContext.current.yuki.settings.themeMode.flow.collectAsStateWithLifecycle()
    return when (mode) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
}

/** Color scheme generated with Material Color Utilities (2025 spec). */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun YukiTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val settings = context.yuki.settings
    val dark = appDarkTheme()
    val amoled by settings.amoledBlack.flow.collectAsStateWithLifecycle()
    val dynamic by settings.dynamicColor.flow.collectAsStateWithLifecycle()

    val themeColor by settings.themeColor.flow.collectAsStateWithLifecycle()
    val styleName by settings.themeStyle.flow.collectAsStateWithLifecycle()

    val seed = if (dynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Color(context.getColor(android.R.color.system_accent1_500))
    } else {
        Color(themeColor)
    }
    val base = remember(seed, dark, styleName) {
        dynamicColorScheme(
            seedColor = seed,
            isDark = dark,
            style = themeStyleOf(styleName),
            specVersion = ColorSpec.SpecVersion.SPEC_2025,
        )
    }
    val scheme = remember(base, dark, amoled) {
        if (dark && amoled) base.pureBlack() else base
    }
    // The system bars follow the app theme, which can differ from the system one.
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !dark
            controller.isAppearanceLightNavigationBars = !dark
        }
    }
    MaterialExpressiveTheme(
        colorScheme = scheme,
        motionScheme = MotionScheme.expressive(),
        shapes = ExpressiveShapes,
        typography = Typography(),
    ) {
        AppAlbumTheme(content)
    }
}
