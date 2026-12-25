package com.nudge.app.ui

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.google.common.truth.Truth.assertThat
import com.nudge.app.testing.ScreenTest
import com.nudge.app.ui.alert.AlertScreen
import com.nudge.app.ui.alert.AlertState
import com.nudge.app.ui.onboarding.Onboarding
import com.nudge.app.ui.shell.LockScreen
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test

/** The first thing the user ever sees, and the one that matters most when it is urgent. */
class FirstAndLastScreensTest : ScreenTest() {
    private fun click(text: String) = compose.onAllNodes(hasText(text) and hasClickAction()).onFirst().performClick()

    @Test fun `onboarding asks for a name and for access`() {
        var result: Pair<String, Boolean>? = null
        show { Onboarding { name, restores -> result = name to restores } }
        waitFor("Forget about forgetting")
        save("onboarding-welcome")
        compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput(" Alex ")
        click("Get started")
        waitFor("Let me reach you")
        save("onboarding-access")
        click(if (compose.onAllNodes(hasText("Continue")).fetchSemanticsNodes().isEmpty()) "Not now" else "Continue")
        compose.waitForIdle()
        assertThat(result).isEqualTo("Alex" to false)
    }

    @Test fun `onboarding in the dark`() {
        show(isDark = true) { Onboarding { _, _ -> } }
        waitFor("Forget about forgetting")
        save("onboarding-welcome-dark")
        click("I have a backup")
        waitFor("Let me reach you")
        save("onboarding-access-dark")
    }

    private fun alert(hidesDetails: Boolean, onAnswer: (String) -> Unit): @androidx.compose.runtime.Composable () -> Unit {
        fillWithDemoData()
        clock.set("2026-12-17T19:00")
        val task = runBlocking { container.tasks.activeTasks.first() }.single { it.task.title == "Finish university application" }
        val state = AlertState(task, waiting = 2, snoozeMinutes = 10, hidesDetails, clock.local())
        return { AlertScreen(task, state, { onAnswer("done") }, { onAnswer("snooze $it") }, { onAnswer("silence") }, { onAnswer("unlock") }) }
    }

    @Test fun `an urgent reminder`() {
        val answers = mutableListOf<String>()
        show(isDark = true, alert(hidesDetails = false) { answers += it })
        waitFor("Finish university application")
        save("alert-dark")
        click("Done")
        click("Snooze for 10 min")
        click("1 hour")
        click("Not now, ask me again later")
        assertThat(answers).containsExactly("done", "snooze 10", "snooze 60", "silence").inOrder()
    }

    @Test fun `an urgent reminder that keeps its secret`() {
        show(isDark = false, alert(hidesDetails = true) { })
        waitFor("An urgent reminder")
        assertThat(compose.onAllNodes(hasText("Finish university application", substring = true)).fetchSemanticsNodes()).isEmpty()
        save("alert-hidden")
    }

    @Test fun `the lock`() {
        var attempts = 0
        show { LockScreen { attempts++ } }
        waitFor("Nudge is locked")
        save("lock")
        click("Unlock")
        assertThat(attempts).isAtLeast(1)
    }
}
