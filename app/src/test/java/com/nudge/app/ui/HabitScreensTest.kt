package com.nudge.app.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.common.truth.Truth.assertThat
import com.nudge.app.domain.habit.HabitDraft
import com.nudge.app.testing.DemoData
import com.nudge.app.testing.ScreenTest
import com.nudge.app.ui.common.containerViewModel
import com.nudge.app.ui.habits.HabitDetailScreen
import com.nudge.app.ui.habits.HabitDetailViewModel
import com.nudge.app.ui.habits.HabitEditorScreen
import com.nudge.app.ui.habits.HabitEditorViewModel
import com.nudge.app.ui.habits.HabitsScreen
import com.nudge.app.ui.habits.HabitsViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.robolectric.annotation.Config

class HabitScreensTest : ScreenTest() {

    private fun habitId(name: String) = runBlocking { container.habits.habits.first().first { it.habit.name == name }.habit.id }

    private fun showHabits(isDark: Boolean = false) = show(isDark) {
        val viewModel = containerViewModel { HabitsViewModel(it) }
        val state by viewModel.state.collectAsStateWithLifecycle()
        HabitsScreen(state, viewModel.interactions, {}, {}, PaddingValues())
    }

    @Test @Config(qualifiers = "w411dp-h1000dp-xhdpi") fun `habit list`() {
        fillWithDemoData()
        showHabits()
        waitFor("Drink water")
        save("habits")
        compose.onNodeWithContentDescription("Read 20 pages, 0 of 1").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasContentDescription("Read 20 pages, done")).fetchSemanticsNodes().isNotEmpty() }
        assertThat(runBlocking { container.habits.find(habitId("Read 20 pages"))!!.isDoneOn(DemoData.today) }).isTrue()
    }

    @Test fun `no habits yet`() {
        showHabits(isDark = true)
        waitFor("Small steps add up")
        save("habits-empty-dark")
    }

    @Test @Config(qualifiers = "w411dp-h1500dp-xhdpi") fun `habit detail`() {
        fillWithDemoData()
        show(isDark = true) {
            val viewModel = containerViewModel { HabitDetailViewModel(it, habitId("Read 20 pages")) }
            val state by viewModel.state.collectAsStateWithLifecycle()
            HabitDetailScreen(state, viewModel.interactions, {}, {})
        }
        waitFor("Read 20 pages")
        save("habit-detail-dark")
    }

    @Test @Config(qualifiers = "w411dp-h1250dp-xhdpi") fun `new habit from an idea`() {
        show {
            val viewModel = containerViewModel { HabitEditorViewModel(it, null, HabitDraft.IDEAS[2], SavedStateHandle()) }
            val state by viewModel.state.collectAsStateWithLifecycle()
            HabitEditorScreen(state, viewModel) {}
        }
        waitFor("New habit")
        save("habit-editor")
        compose.onNodeWithText("Save").performClick()
        val created = runBlocking { container.habits.habits.first { it.isNotEmpty() }.single().habit }
        assertThat(created.name).isEqualTo("Work out")
        assertThat(created.startDate).isEqualTo(DemoData.today)
    }
}
