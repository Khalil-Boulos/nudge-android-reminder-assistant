package com.nudge.app

import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.biometric.AuthenticationRequest
import androidx.biometric.AuthenticationRequest.Biometric.Fallback
import androidx.biometric.AuthenticationRequest.Biometric.Strength
import androidx.biometric.AuthenticationResult
import androidx.biometric.AuthenticationResultCallback
import androidx.biometric.registerForAuthenticationResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.nudge.app.domain.settings.Settings
import com.nudge.app.platform.ScreenLock
import com.nudge.app.ui.NudgeWindow
import com.nudge.app.ui.container
import com.nudge.app.ui.drawBehindSystemBars
import com.nudge.app.ui.onboarding.Onboarding
import com.nudge.app.ui.shell.AppShell
import com.nudge.app.ui.shell.Destination
import com.nudge.app.ui.shell.Destinations
import com.nudge.app.ui.shell.LockScreen
import com.nudge.app.ui.shell.LockState
import com.nudge.app.ui.theme.applyThemeToSystem
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val destinations by viewModels<Destinations>()
    private val lock by viewModels<LockState>()
    private val prompt = registerForAuthenticationResult(
        object : AuthenticationResultCallback {
            override fun onAuthResult(result: AuthenticationResult) {
                if (result.isSuccess()) lock.open()
            }
        },
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        drawBehindSystemBars(isDark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES)
        var isLoaded = false
        // Loading takes a few milliseconds. Whatever happens, the wait for it has to end.
        val deadline = SystemClock.uptimeMillis() + MAX_SPLASH_MILLIS
        splash.setKeepOnScreenCondition { !isLoaded && SystemClock.uptimeMillis() < deadline }
        if (savedInstanceState == null) follow(intent)
        setContent {
            NudgeWindow(container) { settings ->
                SideEffect { isLoaded = true }
                LaunchedEffect(settings.theme) { applyThemeToSystem(this@MainActivity, settings.theme) }
                LaunchedEffect(settings.blockScreenshots, settings.appLock) { protect(settings) }
                Content(settings)
            }
        }
    }

    @Composable
    private fun Content(settings: Settings) {
        // Keeps the place in the app, and anything half written, while the lock is in front of it.
        val holder = rememberSaveableStateHolder()
        val isLockable = remember(settings.appLock, lock.isOpen) { settings.appLock && ScreenLock.isSetUp(this) }
        if (!isLockable) SideEffect { lock.open() }
        when {
            !settings.onboardingDone -> Onboarding { name, restoresBackup ->
                container.scope.launch { container.settings.update { it.copy(userName = name, onboardingDone = true) } }
                if (restoresBackup) destinations.open(Destination.Backup)
            }
            isLockable && !lock.isOpen -> LockScreen(::unlock)
            else -> holder.SaveableStateProvider("app") { AppShell(destinations) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        follow(intent)
    }

    override fun onStart() {
        super.onStart()
        lock.comeBack()
    }

    override fun onStop() {
        super.onStop()
        lock.leave()
    }

    private fun follow(intent: Intent) {
        // Reopened from the list of recent apps: the link has been followed long ago.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        Destination.of(intent)?.let(destinations::open)
    }

    private fun unlock() = prompt.launch(
        AuthenticationRequest.biometricRequest("Unlock Nudge", Fallback.DeviceCredential) { setMinStrength(Strength.Class2) },
    )

    /** Keeps the content out of screenshots and the list of recent apps. */
    private fun protect(settings: Settings) {
        val hidesPreview = settings.blockScreenshots || settings.appLock
        val isSecure = settings.blockScreenshots || (hidesPreview && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU)
        window.setFlags(if (isSecure) WindowManager.LayoutParams.FLAG_SECURE else 0, WindowManager.LayoutParams.FLAG_SECURE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) setRecentsScreenshotEnabled(!hidesPreview)
    }

    private companion object {
        const val MAX_SPLASH_MILLIS = 1_500L
    }
}
