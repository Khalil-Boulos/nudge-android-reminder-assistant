package com.nudge.app.ui

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.nudge.app.testing.ScreenTest
import com.nudge.app.ui.onboarding.Onboarding
import com.nudge.app.ui.shell.AppShell
import com.nudge.app.ui.shell.Destination
import com.nudge.app.ui.shell.Destinations
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The same screens where space is short: small phones, large text, landscape. */
class LayoutsTest : ScreenTest() {
    private val destinations = Destinations()

    private fun tab(name: String) = compose.onAllNodes(hasText(name) and isSelectable()).onFirst().performClick()

    private fun walkThrough(prefix: String) {
        fillWithDemoData()
        show { AppShell(destinations) }
        waitFor("Good afternoon")
        saveScreen("$prefix-home")
        tab("Habits")
        waitFor("This week")
        saveScreen("$prefix-habits")
        tab("Calendar")
        waitFor("December")
        saveScreen("$prefix-calendar")
        val id = runBlocking { container.tasks.activeTasks.first() }.single { it.task.title == "Finish university application" }.task.id
        destinations.open(Destination.Task(id))
        waitFor("Complete")
        saveScreen("$prefix-task")
        destinations.open(Destination.Home)
        waitFor("Remind me to\u2026")
        compose.onAllNodes(hasText("Remind me to\u2026") and hasClickAction()).onFirst().performClick()
        waitFor("Day")
        compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("Water the plants every 3 days at 6pm")
        waitFor("Every 3 days")
        saveScreen("$prefix-capture")
    }

    @Test @Config(qualifiers = "w320dp-h569dp-xhdpi") fun `a small phone`() = walkThrough("small")

    @Test fun `large text`() {
        RuntimeEnvironment.setFontScale(1.6f)
        walkThrough("large")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-land-xhdpi") fun landscape() = walkThrough("land")

    @Test @Config(qualifiers = "w320dp-h569dp-xhdpi") fun `the introduction on a small phone with large text`() {
        RuntimeEnvironment.setFontScale(1.3f)
        show { Onboarding { _, _ -> } }
        waitFor("Forget about forgetting")
        save("small-welcome")
        compose.onAllNodes(hasText("Get started") and hasClickAction()).onFirst().performClick()
        waitFor("Let me reach you")
        save("small-access")
    }
}
