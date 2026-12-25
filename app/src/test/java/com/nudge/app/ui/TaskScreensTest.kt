package com.nudge.app.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.common.truth.Truth.assertThat
import com.nudge.app.domain.model.Priority
import com.nudge.app.testing.ScreenTest
import com.nudge.app.ui.common.containerViewModel
import com.nudge.app.ui.tasks.TaskDetailScreen
import com.nudge.app.ui.tasks.TaskDetailViewModel
import com.nudge.app.ui.tasks.TaskEditorScreen
import com.nudge.app.ui.tasks.TaskEditorViewModel
import com.nudge.app.ui.tasks.TaskView
import com.nudge.app.ui.tasks.TasksScreen
import com.nudge.app.ui.tasks.TasksViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.robolectric.annotation.Config

class TaskScreensTest : ScreenTest() {

    private fun taskId(title: String) = runBlocking { container.tasks.activeTasks.first().first { it.task.title == title }.task.id }

    private fun tasks(isDark: Boolean = false, view: TaskView = TaskView.TODAY): TasksViewModel {
        val viewModel = TasksViewModel(container).apply { show(view) }
        show(isDark) {
            val state by viewModel.state.collectAsStateWithLifecycle()
            val query by viewModel.query.collectAsStateWithLifecycle()
            TasksScreen(state, query, viewModel, {}, {}, PaddingValues())
        }
        waitFor("Tasks")
        return viewModel
    }

    private fun detail(id: Long, isDark: Boolean = false) = show(isDark) {
        val viewModel = containerViewModel { TaskDetailViewModel(it, id) }
        val state by viewModel.state.collectAsStateWithLifecycle()
        TaskDetailScreen(state, viewModel, {}, {}, {})
    }

    private fun editor(id: Long?, isDark: Boolean = false) = show(isDark) {
        val viewModel = containerViewModel { TaskEditorViewModel(it, id, null, SavedStateHandle()) }
        val state by viewModel.state.collectAsStateWithLifecycle()
        TaskEditorScreen(state, viewModel) {}
    }

    @Test fun `task list in all its views`() {
        fillWithDemoData()
        val viewModel = tasks()
        waitFor("Return the library books")
        save("tasks-today")
        viewModel.show(TaskView.UPCOMING)
        waitFor("Submit lab report")
        save("tasks-upcoming")
        viewModel.show(TaskView.COMPLETED)
        waitFor("Morning run")
        save("tasks-completed")
        viewModel.search("reference 22")
        waitFor("No match for", substring = true)
        save("tasks-search-empty")
        // Found through its note.
        viewModel.search("2214")
        waitFor("Finish university application")
        compose.onNodeWithText("Open").assertIsDisplayed()
    }

    @Test fun `filter and sort sheet`() {
        fillWithDemoData()
        tasks(isDark = true, view = TaskView.ALL)
        waitFor("Return the library books")
        compose.onNodeWithContentDescription("Filter and sort").performClick()
        compose.waitForIdle()
        saveScreen("tasks-filter-dark")
        compose.onNodeWithText("Reset").assertExists()
    }

    @Test @Config(qualifiers = "w411dp-h1250dp-xhdpi") fun `detail with checklist, notes and history`() {
        fillWithDemoData()
        detail(taskId("Finish university application"))
        waitFor("Upload transcripts")
        save("task-detail")
    }

    @Test fun `later sheet`() {
        fillWithDemoData()
        detail(taskId("Water the plants"), isDark = true)
        waitFor("Water the plants")
        compose.onNodeWithText("Later").performClick()
        compose.waitForIdle()
        saveScreen("task-later-dark")
    }

    @Test @Config(qualifiers = "w411dp-h1250dp-xhdpi") fun `editor for an existing task`() {
        fillWithDemoData()
        editor(taskId("Finish university application"))
        waitFor("Finish university application")
        save("task-editor")
    }

    @Test fun `creating a task from the editor`() {
        editor(null)
        waitFor("New task")
        compose.onNodeWithContentDescription("What do you want to remember?").performTextInput("Renew passport")
        compose.onNodeWithText("Urgent").performClick()
        compose.waitForIdle()
        save("task-editor-new")
        compose.onNodeWithText("Save").performClick()
        val created = runBlocking { container.tasks.activeTasks.first { it.isNotEmpty() }.single().task }
        assertThat(created.title).isEqualTo("Renew passport")
        assertThat(created.priority).isEqualTo(Priority.URGENT)
    }

    @Test fun `picking a date and a repeat rule`() {
        editor(null, isDark = true)
        waitFor("No date")
        compose.onNodeWithText("No date").performClick()
        compose.waitForIdle()
        saveScreen("when-sheet-dark")
        compose.onNodeWithText("Tomorrow").performClick()
        compose.onNodeWithText("6:00 PM").performClick()
        compose.onNodeWithText("Tomorrow, 6:00 PM").performClick()
        waitFor("Tomorrow, 6:00 PM")
        compose.onNodeWithText("Doesn\u2019t repeat").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Custom").performClick()
        compose.waitForIdle()
        saveScreen("repeat-sheet-dark")
    }
}
