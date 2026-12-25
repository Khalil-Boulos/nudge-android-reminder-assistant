package com.nudge.app.ui

import android.app.NotificationManager
import android.content.Context
import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.nudge.app.domain.model.Priority
import com.nudge.app.domain.model.Slot
import com.nudge.app.testing.DemoData
import com.nudge.app.testing.ScreenTest
import com.nudge.app.ui.shell.AppShell
import com.nudge.app.ui.shell.Destination
import com.nudge.app.ui.shell.Destinations
import java.time.LocalTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The whole app in one window: getting around, and adding things from wherever you are. */
class AppShellTest : ScreenTest() {
    private val destinations = Destinations()

    private fun open(isDark: Boolean = false) = show(isDark) { AppShell(destinations) }

    private fun click(matcher: SemanticsMatcher) = compose.onAllNodes(matcher).onFirst().performClick()
    private fun click(text: String) = click(hasText(text) and hasClickAction())
    private fun tab(name: String) = click(hasText(name) and isSelectable())
    private fun type(text: String) = compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput(text)

    @Test fun `the tabs point out what needs attention`() {
        fillWithDemoData()
        // One task is overdue, and notifications are switched off.
        val app = ApplicationProvider.getApplicationContext<Context>()
        shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(false)
        show { AppShell(destinations) }
        compose.waitUntil(10_000) { compose.onAllNodes(isSelectable() and hasContentDescription("Something is overdue") and hasText("Tasks")).fetchSemanticsNodes().size == 1 }
        compose.waitUntil(10_000) { compose.onAllNodes(isSelectable() and hasContentDescription("Reminders may not reach you") and hasText("Settings")).fetchSemanticsNodes().size == 1 }
        saveScreen("shell-attention")
    }

    @Test fun `every tab opens`() {
        fillWithDemoData()
        open()
        waitFor("Finish university application")
        saveScreen("shell-home")
        tab("Tasks")
        waitFor("Pay the internet bill")
        compose.onNode(hasText("Tasks") and isSelectable()).assertIsSelected()
        saveScreen("shell-tasks")
        tab("Habits")
        waitFor("Drink water")
        saveScreen("shell-habits")
        tab("Calendar")
        waitFor("December")
        tab("Settings")
        waitFor("New reminders")
        saveScreen("shell-settings")
        tab("Home")
        waitFor("Finish university application")
    }

    /** Holds a swipe from the edge at each of these points and then lets go or takes it back. */
    private fun swipeBack(back: OnBackPressedDispatcher, vararg stops: Float, isTakenBack: Boolean = false, atRest: () -> Unit = {}) {
        fun touch(progress: Float) = BackEventCompat(progress * 400, 500f, progress, BackEventCompat.EDGE_LEFT)
        compose.runOnIdle { back.dispatchOnBackStarted(touch(0f)) }
        stops.forEach { progress -> compose.runOnIdle { back.dispatchOnBackProgressed(touch(progress)) }; compose.waitForIdle() }
        atRest()
        compose.runOnIdle { if (isTakenBack) back.dispatchOnBackCancelled() else back.onBackPressed() }
        compose.waitForIdle()
    }

    private fun openWithBack(isDark: Boolean = false): OnBackPressedDispatcher {
        fillWithDemoData()
        lateinit var back: OnBackPressedDispatcher
        show(isDark) {
            back = checkNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
            AppShell(destinations)
        }
        return back
    }

    @Test fun `swiping back shows where it leads, and can be taken back`() {
        val back = openWithBack()
        tab("Settings")
        click("Appearance")
        waitFor("Weeks start on")
        compose.onNodeWithText("If you miss one").assertDoesNotExist()

        swipeBack(back, 0.1f, 0.3f, isTakenBack = true) {
            waitFor("If you miss one")
            compose.onNodeWithText("Weeks start on").assertIsDisplayed()
            saveScreen("shell-back-swipe")
        }
        waitUntilGone("If you miss one")
        compose.onNodeWithText("Weeks start on").assertIsDisplayed()

        swipeBack(back, 0.2f, 0.5f)
        waitUntilGone("Weeks start on")
        compose.onNodeWithText("If you miss one").assertIsDisplayed()
    }

    @Test fun `swiping back leads from a task to the list and from there to the dashboard`() {
        val back = openWithBack(isDark = true)
        tab("Tasks")
        waitFor("Pay the internet bill")
        click("Pay the internet bill")
        waitFor("High priority")
        swipeBack(back, 0.2f, 0.35f) { saveScreen("shell-back-swipe-dark") }
        waitUntilGone("High priority")
        compose.onNode(hasText("Tasks") and isSelectable()).assertIsSelected()
        swipeBack(back, 0.2f, 0.6f) { saveScreen("shell-back-swipe-tab") }
        compose.onNode(hasText("Home") and isSelectable()).assertIsSelected()
        waitFor("Finish university application")
    }

    private fun waitUntilGone(text: String) = compose.waitUntil(10_000) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isEmpty() }

    @Test fun `the bar never leaves its place, not even while a tab is still loading`() {
        fun assertBarStays(situation: String) = repeat(40) { frame ->
            compose.mainClock.advanceTimeByFrame()
            val bar = compose.onAllNodes(hasText("Settings") and isSelectable()).fetchSemanticsNodes().singleOrNull() ?: return@repeat
            assertWithMessage("$situation, frame $frame").that(bar.boundsInRoot.bottom).isEqualTo(compose.onRoot().fetchSemanticsNode().size.height.toFloat())
        }
        fillWithDemoData()
        compose.mainClock.autoAdvance = false
        open()
        assertBarStays("Start")
        listOf("Tasks", "Habits", "Calendar", "Settings", "Home").forEach { name ->
            tab(name)
            assertBarStays(name)
            compose.onNode(hasText(name) and isSelectable()).assertIsSelected()
        }
    }

    @Test fun `a sentence becomes a reminder`() {
        fillWithDemoData()
        open()
        waitFor("Finish university application")
        click(hasText("Remind me to\u2026") and hasClickAction())
        waitFor("Day")
        saveScreen("capture-empty")
        type("Hand in the essay tomorrow at 5pm urgent")
        waitFor("Hand in the essay  \u00B7  tomorrow at 5:00 PM")
        saveScreen("capture")
        click("Add")
        waitFor("Edit")
        saveScreen("capture-added")
        val task = runBlocking { container.tasks.activeTasks.first() }.single { it.task.title == "Hand in the essay" }.task
        assertThat(task.due).isEqualTo(Slot(DemoData.today.plusDays(1), LocalTime.of(17, 0)))
        assertThat(task.priority).isEqualTo(Priority.URGENT)
        // The confirmation leads straight to the editor.
        click("Edit")
        waitFor("Edit task")
    }

    @Test fun `what was understood can be corrected with a tap`() {
        fillWithDemoData()
        open(isDark = true)
        waitFor("Finish university application")
        click(hasText("Remind me to\u2026") and hasClickAction())
        waitFor("Day")
        type("Call the bank")
        click("Day")
        waitFor("Next week")
        saveScreen("capture-day-dark")
        click("Next week")
        waitFor("Mon 21 Dec")
        click("Time")
        waitFor("9:00 AM")
        click("9:00 AM")
        waitFor("Call the bank  \u00B7  Mon 21 Dec at 9:00 AM")
        click("Add")
        waitFor("Edit")
        val task = runBlocking { container.tasks.activeTasks.first() }.single { it.task.title == "Call the bank" }.task
        assertThat(task.due).isEqualTo(Slot(DemoData.today.plusDays(4), LocalTime.of(9, 0)))
    }

    @Test fun `changed defaults apply to the next capture`() {
        open()
        waitFor("Settings")
        click(hasText("Remind me to\u2026") and hasClickAction())
        waitFor("Medium")
        click("More options")
        waitFor("New task")
        click(hasContentDescription("Close"))
        configure { it.copy(defaultPriority = Priority.HIGH) }
        waitFor("Remind me to\u2026")
        click(hasText("Remind me to\u2026") and hasClickAction())
        waitFor("High")
    }

    @Test fun `links from outside open the right screen`() {
        fillWithDemoData()
        open()
        waitFor("Finish university application")
        val id = runBlocking { container.tasks.activeTasks.first() }.single { it.task.title == "Submit lab report" }.task.id
        destinations.open(Destination.Task(id))
        waitFor("Submit lab report")
        waitFor("Complete")
        saveScreen("shell-task")
        destinations.open(Destination.Backup)
        waitFor("Backup and export")
        destinations.open(Destination.Home)
        waitFor("Finish university application")
    }

    @Test @Config(qualifiers = "w900dp-h1200dp-mdpi") fun `a tablet gets a side bar`() {
        fillWithDemoData()
        open()
        waitFor("Finish university application")
        saveScreen("shell-tablet")
        tab("Calendar")
        waitFor("December")
        saveScreen("shell-tablet-calendar")
    }
}
