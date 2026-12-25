package com.nudge.app.ui.tasks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nudge.app.di.AppContainer
import com.nudge.app.domain.model.Category
import com.nudge.app.domain.model.Subtask
import com.nudge.app.domain.model.TaskDetails
import com.nudge.app.domain.model.TaskNote
import com.nudge.app.domain.settings.Settings
import com.nudge.app.domain.task.TaskDraft
import com.nudge.app.ui.common.TaskInteractions
import com.nudge.app.ui.common.minutes
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

sealed interface TaskDetailState {
    data object Loading : TaskDetailState

    /** Deleted, or opened from a notification that has outlived its task. */
    data object Gone : TaskDetailState

    data class Showing(val details: TaskDetails, val category: Category?, val settings: Settings, val now: Instant, val zone: ZoneId) : TaskDetailState
}

class TaskDetailViewModel(private val container: AppContainer, private val taskId: Long) : ViewModel() {

    val tasks = TaskInteractions(container)

    val state: StateFlow<TaskDetailState> = combine(
        container.tasks.details(taskId), container.categories.categories, container.settings.settings, container.clock.minutes(),
    ) { details, categories, settings, now ->
        if (details == null) {
            TaskDetailState.Gone
        } else {
            TaskDetailState.Showing(details, categories.firstOrNull { it.id == details.task.categoryId }, settings, now, container.clock.zone())
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TaskDetailState.Loading)

    fun toggle(item: Subtask) = launch { container.tasks.setSubtaskDone(item.id, !item.isDone) }
    fun addItem(title: String) = launch { container.tasks.addSubtask(taskId, title.trim()) }
    fun deleteItem(item: Subtask) = launch { container.tasks.deleteSubtask(item.id) }
    fun addNote(text: String) = launch { container.tasks.addNote(taskId, text.trim(), container.clock.now()) }

    fun deleteNote(note: TaskNote) = launch {
        container.tasks.deleteNote(note.id)
        container.messages.show("Note deleted", "Undo") { container.tasks.addNote(taskId, note.text, note.createdAt) }
    }

    /** A copy to start from: same settings, nothing ticked off. */
    fun copy(details: TaskDetails): TaskDraft = TaskDraft.of(details).let { draft -> draft.copy(checklist = draft.checklist.map { it.copy(isDone = false) }) }

    private fun launch(block: suspend () -> Unit) {
        container.scope.launch { block() }
    }
}
