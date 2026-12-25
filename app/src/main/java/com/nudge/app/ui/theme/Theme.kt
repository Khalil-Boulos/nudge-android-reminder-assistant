package com.nudge.app.ui.theme

import android.app.UiModeManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nudge.app.domain.model.CategoryColor
import com.nudge.app.domain.settings.ThemeMode

private val LocalNudgeColors = staticCompositionLocalOf { LightNudgeColors }

private val NudgeShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

object NudgeTheme {
    val colors: NudgeColors
        @Composable @ReadOnlyComposable get() = LocalNudgeColors.current

    @Composable @ReadOnlyComposable
    fun tone(color: CategoryColor): Tone = color.tone(LocalNudgeColors.current.isDark)
}

@Composable
fun ThemeMode.isDark(): Boolean = when (this) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun NudgeTheme(isDark: Boolean = isSystemInDarkTheme(), useWallpaperColors: Boolean = false, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val colors = remember(isDark, useWallpaperColors, context) {
        if (useWallpaperColors && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            wallpaperNudgeColors(if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context), isDark)
        } else {
            if (isDark) DarkNudgeColors else LightNudgeColors
        }
    }
    CompositionLocalProvider(LocalNudgeColors provides colors) {
        MaterialTheme(colorScheme = remember(colors) { colors.toColorScheme() }, typography = NudgeTypography, shapes = NudgeShapes, content = content)
    }
}

/** Lets Android draw the launch screen and window in the chosen theme as well, so there is no flash on start. */
fun applyThemeToSystem(context: Context, mode: ThemeMode) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    context.getSystemService(UiModeManager::class.java).setApplicationNightMode(
        when (mode) {
            ThemeMode.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
            ThemeMode.LIGHT -> UiModeManager.MODE_NIGHT_NO
            ThemeMode.DARK -> UiModeManager.MODE_NIGHT_YES
        },
    )
}
