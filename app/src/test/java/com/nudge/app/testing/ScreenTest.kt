package com.nudge.app.testing

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.nudge.app.di.AppContainer
import com.nudge.app.domain.format.Formats
import com.nudge.app.domain.settings.Settings
import com.nudge.app.ui.common.LocalContainer
import com.nudge.app.ui.common.LocalFormats
import com.nudge.app.ui.theme.NudgeTheme
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/**
 * Renders real screens on a real database. Run with `-PrecordScreenshots` to write what they look like to
 * `app/build/screenshots`; without it the same tests check that everything can be drawn and used.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xhdpi", application = Application::class)
abstract class ScreenTest {
    @get:Rule val compose = createComposeRule()

    val clock = FakeClock(DemoData.NOW)
    lateinit var container: AppContainer
    private val zone = TimeZone.getDefault()

    @Before fun prepare() {
        TimeZone.setDefault(TimeZone.getTimeZone(clock.zone()))
        Locale.setDefault(Locale.UK)
        container = AppContainer(ApplicationProvider.getApplicationContext(), clock)
    }

    @After fun cleanUp() {
        container.shutDown()
        TimeZone.setDefault(zone)
    }

    fun configure(change: (Settings) -> Settings) = runBlocking { container.settings.update(change) }

    fun fillWithDemoData() = runBlocking { DemoData.fill(container, clock) }

    fun show(isDark: Boolean = false, content: @Composable () -> Unit) {
        compose.setContent {
            CompositionLocalProvider(LocalContainer provides container, LocalFormats provides Formats()) {
                NudgeTheme(isDark) { Box(Modifier.fillMaxSize().background(NudgeTheme.colors.background)) { content() } }
            }
        }
        compose.waitForIdle()
    }

    /** Data arrives from background threads, so wait for something recognisable instead of a fixed time. */
    fun waitFor(text: String, substring: Boolean = false) = try {
        compose.waitUntil(10_000) { compose.onAllNodes(hasText(text, substring)).fetchSemanticsNodes().isNotEmpty() }
    } catch (e: ComposeTimeoutException) {
        throw AssertionError("\"$text\" did not appear. On screen:\n" + compose.onAllNodes(isRoot()).printToString(maxDepth = 30), e)
    }

    fun save(name: String) {
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/screenshots/$name.png")
    }

    /** Includes dialogs and sheets, which live in windows of their own. */
    fun saveScreen(name: String) {
        compose.waitForIdle()
        @OptIn(ExperimentalRoborazziApi::class)
        captureScreenRoboImage("build/screenshots/$name.png")
    }
}

/** Ends the app's background work, so that none of it reaches into the next test. */
fun AppContainer.shutDown() {
    val work = scope.coroutineContext.job
    work.cancel()
    val deadline = System.nanoTime() + 5_000_000_000
    while (!work.isCompleted && System.nanoTime() < deadline) {
        ShadowLooper.idleMainLooper()
        Thread.sleep(2)
    }
}
