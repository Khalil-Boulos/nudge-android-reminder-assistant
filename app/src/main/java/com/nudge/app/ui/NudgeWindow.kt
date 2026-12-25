package com.nudge.app.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nudge.app.NudgeApp
import com.nudge.app.di.AppContainer
import com.nudge.app.domain.settings.Settings
import com.nudge.app.platform.deviceFormats
import com.nudge.app.ui.common.LocalContainer
import com.nudge.app.ui.common.LocalFormats
import com.nudge.app.ui.common.OnResume
import com.nudge.app.ui.theme.NudgeTheme
import com.nudge.app.ui.theme.isDark

val Context.container: AppContainer get() = (applicationContext as NudgeApp).container

/** What every window of the app starts with: the user's settings, theme and way of writing dates. Empty until they are loaded. */
@Composable
fun NudgeWindow(container: AppContainer, content: @Composable (Settings) -> Unit) {
    val settings = container.settings.settings.collectAsStateWithLifecycle(null).value ?: return
    val context = LocalContext.current
    // The 12/24-hour setting may have been changed while the app was in the background.
    var visit by remember { mutableIntStateOf(0) }
    OnResume { visit++ }
    val formats = remember(context, settings.firstDayOfWeek, visit) { deviceFormats(context, settings.firstDayOfWeek) }
    val isDark = settings.theme.isDark()
    CompositionLocalProvider(LocalContainer provides container, LocalFormats provides formats) {
        NudgeTheme(isDark, settings.useWallpaperColors) { content(settings) }
    }
    val activity = context as? ComponentActivity ?: return
    LaunchedEffect(activity, isDark) { activity.drawBehindSystemBars(isDark) }
}

/**
 * Transparent system bars whose icons fit the theme of the app rather than that of the phone. Done by hand, because
 * `enableEdgeToEdge` repeats its first call whenever the phone's configuration changes, even if the theme is another by then.
 */
fun ComponentActivity.drawBehindSystemBars(isDark: Boolean) {
    // AppShell provides the contrast that three-button navigation needs, in the color of the app.
    WindowCompat.enableEdgeToEdge(window)
    WindowCompat.getInsetsController(window, window.decorView).apply {
        isAppearanceLightStatusBars = !isDark
        isAppearanceLightNavigationBars = !isDark
    }
}
