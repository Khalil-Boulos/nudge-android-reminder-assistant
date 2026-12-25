package com.nudge.app.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.common.truth.Truth.assertThat
import com.nudge.app.testing.ScreenTest
import com.nudge.app.ui.calendar.CalendarScreen
import com.nudge.app.ui.calendar.CalendarViewModel
import java.time.LocalDate
import org.junit.Test
import org.robolectric.annotation.Config

class CalendarScreenTest : ScreenTest() {
    private fun showCalendar(isDark: Boolean = false): CalendarViewModel {
        val viewModel = CalendarViewModel(container)
        show(isDark) {
            val state by viewModel.state.collectAsStateWithLifecycle()
            CalendarScreen(state, viewModel, {}, {}, PaddingValues())
        }
        return viewModel
    }

    @Test @Config(qualifiers = "w411dp-h1250dp-xhdpi") fun `month and day`() {
        fillWithDemoData()
        showCalendar()
        waitFor("December")
        save("calendar")
        compose.onAllNodes(hasContentDescription("Tuesday, 22 December", substring = true)).onFirst().performClick()
        waitFor("Tue 22 Dec")
        compose.onAllNodes(hasText("Submit lab report")).onFirst().assertIsDisplayed()
        compose.onNodeWithContentDescription("Next month").performClick()
        waitFor("Jan 2027")
        // The day below follows the month.
        waitFor("Fri 1 Jan")
    }

    @Test fun `today stays selected when the day changes, another day stays put`() {
        clock.set("2026-12-31T23:59:59.900")
        val viewModel = showCalendar()
        fun isSelected(day: String) = compose.onAllNodes(hasContentDescription(day, substring = true) and isSelected()).fetchSemanticsNodes().isNotEmpty()
        compose.waitUntil(5_000) { isSelected("Thursday, 31 December") }
        clock.set("2027-01-01T23:59:59.900")
        compose.waitUntil(5_000) { isSelected("Friday, 1 January") }
        waitFor("January")

        viewModel.select(LocalDate.parse("2027-01-20"))
        compose.waitUntil(5_000) { isSelected("Wednesday, 20 January") }
        clock.set("2027-01-02T08:00:59.900")
        waitFor("in 2 weeks")
        assertThat(isSelected("Wednesday, 20 January")).isTrue()
    }

    @Test fun `calendar in the dark`() {
        fillWithDemoData()
        showCalendar(isDark = true)
        waitFor("December")
        save("calendar-dark")
    }
}
