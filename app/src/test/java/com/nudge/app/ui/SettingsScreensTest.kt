package com.nudge.app.ui

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.nudge.app.domain.model.Priority
import com.nudge.app.domain.settings.Settings
import com.nudge.app.domain.settings.ThemeMode
import com.nudge.app.testing.ScreenTest
import com.nudge.app.ui.shell.AppShell
import com.nudge.app.ui.shell.Destinations
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.robolectric.annotation.Config

/** Every settings page opens, looks right, and changes what it says it changes. */
@Config(qualifiers = "w411dp-h1100dp-xhdpi")
class SettingsScreensTest : ScreenTest() {
    private val destinations = Destinations()

    private fun open(page: String, isDark: Boolean = false) {
        show(isDark) { AppShell(destinations) }
        waitFor("Settings")
        click(hasText("Settings") and isSelectable())
        waitFor(page)
        click(page)
        compose.waitForIdle()
    }

    private fun click(matcher: SemanticsMatcher) = compose.onAllNodes(matcher).onFirst().performClick()
    private fun click(text: String) = click(hasText(text) and hasClickAction())
    private fun toggle(text: String) = compose.onAllNodes(hasText(text) and isToggleable()).onFirst().performScrollTo().performClick()
    private fun settings(): Settings = runBlocking { container.settings.current() }
    private fun waitForSettings(condition: (Settings) -> Boolean) = compose.waitUntil(5_000) { condition(settings()) }

    @Test fun `new reminders`() {
        open("New reminders")
        waitFor("Automatic")
        click("High")
        waitForSettings { it.defaultPriority == Priority.HIGH }
        click("15 min")
        waitForSettings { it.snoozeMinutes == 15 }
        save("settings-new-reminders")
    }

    @Test fun `if you miss one`() {
        open("If you miss one", isDark = true)
        waitFor("How often")
        save("settings-follow-ups-dark")
        toggle("Remind me until it\u2019s done")
        waitForSettings { !it.repeatUntilDone }
    }

    @Test fun `sound and alerts`() {
        open("Sound and alerts")
        waitFor("Keep ringing")
        save("settings-alerts")
        toggle("Keep ringing")
        waitForSettings { it.ringUntilAnswered != Settings().ringUntilAnswered }
    }

    @Test fun `daily summaries`() {
        open("Daily summaries")
        waitFor("Morning briefing")
        save("settings-summaries")
        val before = settings().eveningReview
        toggle("Evening check-in")
        waitForSettings { it.eveningReview != before }
    }

    @Test fun appearance() {
        open("Appearance")
        waitFor("Weeks start on")
        compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("Alex")
        waitForSettings { it.userName == "Alex" }
        click("Dark")
        waitForSettings { it.theme == ThemeMode.DARK }
        save("settings-appearance")
    }

    @Test fun categories() {
        open("Categories")
        waitFor("New category")
        save("settings-categories")
        click("New category")
        waitFor("Name")
        compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("health")
        click("Save")
        waitFor("There already is a category with this name.")
        compose.onAllNodes(hasSetTextAction()).onFirst().performTextClearance()
        compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("Garden")
        saveScreen("settings-category-new")
        click("Save")
        compose.waitUntil(10_000) { runBlocking { container.categories.all() }.any { it.name == "Garden" } }
        waitFor("Garden")
    }

    @Test fun `quick capture`() {
        open("Quick capture")
        waitFor("From anywhere")
        save("settings-quick-capture")
    }

    @Test fun backup() {
        open("Backup and export", isDark = true)
        waitFor("Back up now")
        save("settings-backup-dark")
    }

    @Test fun privacy() {
        open("Privacy")
        waitFor("Block screenshots")
        save("settings-privacy")
        toggle("On the lock screen")
        waitForSettings { it.hideOnLockScreen }
        click("Delete all data")
        waitFor("Delete everything?")
        saveScreen("settings-delete-everything")
    }

    @Test fun `about and licence`() {
        open("About Nudge")
        waitFor("Typeface: Onest")
        save("settings-about")
        click("Typeface: Onest")
        waitFor("Copyright", substring = true)
    }

    @Test fun `reliable reminders`() {
        show { AppShell(destinations) }
        waitFor("Settings")
        click(hasText("Settings") and isSelectable())
        waitFor("Reminders", substring = true)
        save("settings")
        click(hasText("Reminders are working") or hasText("Reminders may not reach you"))
        waitFor("Send a test reminder")
        save("settings-health")
        click(hasContentDescription("Back"))
        waitFor("New reminders")
    }
}
