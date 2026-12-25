package com.nudge.app.ui

import android.app.Activity
import android.content.Intent
import android.content.res.Configuration
import android.view.WindowManager
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.nudge.app.MainActivity
import com.nudge.app.NudgeApp
import com.nudge.app.domain.model.Priority
import com.nudge.app.domain.model.Task
import com.nudge.app.domain.settings.ThemeMode
import com.nudge.app.domain.task.TaskDraft
import com.nudge.app.testing.shutDown
import com.nudge.app.ui.alert.AlertActivity
import com.nudge.app.ui.alert.ReminderOptionsActivity
import com.nudge.app.ui.capture.QuickCaptureActivity
import java.time.Duration
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The real windows with the real application behind them, opened the way Android opens them. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xhdpi", application = NudgeApp::class)
class ActivitiesTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val app: NudgeApp get() = ApplicationProvider.getApplicationContext()
    private val container get() = app.container

    @After fun stop() = container.shutDown()

    private fun waitFor(text: String, substring: Boolean = false) =
        compose.waitUntil(10_000) { compose.onAllNodes(hasText(text, substring)).fetchSemanticsNodes().isNotEmpty() }

    private fun click(text: String) = compose.onAllNodes(hasText(text) and hasClickAction()).onFirst().performClick()
    private fun tasks(): List<Task> = runBlocking { container.tasks.activeTasks.first() }.map { it.task }
    private fun skipOnboarding() = runBlocking { container.settings.update { it.copy(onboardingDone = true) } }

    private fun ActivityScenario<out Activity>.waitUntilFinished() =
        compose.waitUntil(5_000) { state == Lifecycle.State.DESTROYED || runCatching { var done = false; onActivity { done = it.isFinishing }; done }.getOrDefault(true) }

    /** An urgent task that came due a moment ago and has been announced. */
    private fun urgentTaskThatIsDue(title: String): Long = runBlocking {
        val now = container.clock.local()
        val id = container.taskActions.create(
            TaskDraft(title = title, categoryId = 1, priority = Priority.URGENT, date = now.toLocalDate(), times = listOf(now.toLocalTime().withSecond(0).withNano(0))), fallbackCategory = 1,
        )
        container.tasks.updateAlert(id) { it.alert.copy(lastAlertAt = container.clock.now().plusSeconds(1)) }
        id
    }

    @Test fun `the first start leads through the introduction to the dashboard`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            waitFor("Forget about forgetting")
            click("Get started")
            waitFor("Let me reach you")
            click(if (compose.onAllNodes(hasText("Continue")).fetchSemanticsNodes().isEmpty()) "Not now" else "Continue")
            waitFor("Remind me to\u2026")
        }
        assertThat(runBlocking { container.settings.current() }.onboardingDone).isTrue()
    }

    @Test fun `the system bars follow the theme of the app, not that of the phone`() {
        skipOnboarding()
        runBlocking { container.settings.update { it.copy(theme = ThemeMode.DARK) } }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            fun hasLightBars(): Boolean {
                var result = true
                scenario.onActivity { result = WindowCompat.getInsetsController(it.window, it.window.decorView).isAppearanceLightStatusBars }
                return result
            }
            waitFor("Remind me to\u2026")
            compose.waitUntil(5_000) { !hasLightBars() }
            scenario.onActivity { it.window.decorView.dispatchConfigurationChanged(Configuration(it.resources.configuration)) }
            assertThat(hasLightBars()).isFalse()
        }
    }

    @Test fun `a notification opens its task`() {
        skipOnboarding()
        val id = runBlocking { container.taskActions.create(TaskDraft(title = "Renew passport", categoryId = 1), fallbackCategory = 1) }
        ActivityScenario.launch<MainActivity>(Intent(Intent.ACTION_VIEW, "nudge://task/$id".toUri(), app, MainActivity::class.java)).use {
            waitFor("Renew passport")
            waitFor("Complete")
        }
    }

    @Test fun `shared text becomes a task`() {
        skipOnboarding()
        val intent = Intent(Intent.ACTION_SEND).setClass(app, QuickCaptureActivity::class.java).setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, "A good article").putExtra(Intent.EXTRA_TEXT, "https://example.com/article")
        ActivityScenario.launch<QuickCaptureActivity>(intent).use { scenario ->
            waitFor("A good article", substring = true)
            click("Add")
            compose.waitUntil(5_000) { tasks().isNotEmpty() }
            scenario.waitUntilFinished()
        }
        assertThat(tasks().single().title).isEqualTo("A good article")
        assertThat(tasks().single().description).isEqualTo("https://example.com/article")
    }

    @Test fun `selected text can go to the full editor`() {
        skipOnboarding()
        val intent = Intent(Intent.ACTION_PROCESS_TEXT).setClass(app, QuickCaptureActivity::class.java).setType("text/plain")
            .putExtra(Intent.EXTRA_PROCESS_TEXT, "Dinner with Kim on Friday at 8pm")
        ActivityScenario.launch<QuickCaptureActivity>(intent).use { scenario ->
            waitFor("Dinner with Kim", substring = true)
            click("More options")
            scenario.waitUntilFinished()
        }
        val next = shadowOf(app).nextStartedActivity
        assertThat(next.component!!.className).isEqualTo(MainActivity::class.java.name)
        ActivityScenario.launch<MainActivity>(next).use {
            waitFor("New task")
            waitFor("Dinner with Kim")
        }
    }

    @Test fun `urgent reminders are answered one after the other`() {
        skipOnboarding()
        val first = urgentTaskThatIsDue("Take the medicine")
        urgentTaskThatIsDue("Leave for the airport")
        ActivityScenario.launch<AlertActivity>(Intent(Intent.ACTION_VIEW, "nudge://alert/$first".toUri(), app, AlertActivity::class.java)).use { scenario ->
            waitFor("Take the medicine")
            waitFor("1 more urgent reminder after this")
            click("Done")
            waitFor("Leave for the airport")
            click("Snooze for 10 min")
            scenario.waitUntilFinished()
        }
        assertThat(tasks().map { it.title }).containsExactly("Leave for the airport")
        val left = Duration.between(container.clock.now(), tasks().single().alert.snoozedUntil)
        assertThat(left.toMinutes()).isIn(8L..10L)
    }

    @Test fun `an unanswered alert lets the display sleep after a while, every time it comes back`() {
        skipOnboarding()
        val alert = Intent(Intent.ACTION_VIEW, "nudge://alert/${urgentTaskThatIsDue("Take the medicine")}".toUri(), app, AlertActivity::class.java)
        ActivityScenario.launch<AlertActivity>(alert).use { scenario ->
            fun keepsScreenOn(): Boolean {
                var isOn = false
                scenario.onActivity { isOn = it.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0 }
                return isOn
            }
            waitFor("Take the medicine")
            assertThat(keepsScreenOn()).isTrue()
            compose.mainClock.advanceTimeBy(125_000)
            assertThat(keepsScreenOn()).isFalse()

            scenario.onActivity { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(it, alert) }
            assertThat(keepsScreenOn()).isTrue()
            compose.mainClock.advanceTimeBy(125_000)
            assertThat(keepsScreenOn()).isFalse()
        }
    }

    @Test fun `more options on a notification`() {
        skipOnboarding()
        val id = urgentTaskThatIsDue("Take the medicine")
        ActivityScenario.launch<ReminderOptionsActivity>(Intent(Intent.ACTION_VIEW, "nudge://options/$id".toUri(), app, ReminderOptionsActivity::class.java)).use { scenario ->
            waitFor("Take the medicine")
            click("Done")
            scenario.waitUntilFinished()
        }
        compose.waitUntil(5_000) { tasks().isEmpty() }
    }

    @Test fun `a task that is gone closes its options`() {
        skipOnboarding()
        ActivityScenario.launch<ReminderOptionsActivity>(Intent(Intent.ACTION_VIEW, "nudge://options/99".toUri(), app, ReminderOptionsActivity::class.java)).use { it.waitUntilFinished() }
    }
}
