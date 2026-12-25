package com.nudge.app.ui.tasks

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nudge.app.di.AppContainer
import com.nudge.app.domain.model.Category
import com.nudge.app.domain.settings.Settings
import com.nudge.app.domain.task.TaskDraft
import com.nudge.app.ui.common.minutes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDateTime

data class TaskEditorState(
    val draft: TaskDraft, val isNew: Boolean, val isChanged: Boolean, val categories: List<Category>, val settings: Settings, val now: LocalDateTime,
)

/** Edits a copy of the task. What has been typed survives rotation and the app being closed in the background. */
class TaskEditorViewModel(
    private val container: AppContainer, private val taskId: Long?, start: TaskDraft?, private val saved: SavedStateHandle,
) : ViewModel() {

    /** The draft as it was when editing began, and as it is now. */
    private val drafts = MutableStateFlow<Pair<TaskDraft, TaskDraft>?>(null)

    val state: StateFlow<TaskEditorState?> = combine(
        drafts, container.categories.categories, container.settings.settings, container.clock.minutes(),
    ) { drafts, categories, settings, now ->
        drafts?.let { (original, draft) ->
            TaskEditorState(draft, taskId == null, draft != original, categories, settings, now.atZone(container.clock.zone()).toLocalDateTime())
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        viewModelScope.launch {
            val original = saved.get<String>(ORIGINAL)?.let(TaskDraft::fromJson)
                ?: taskId?.let { id -> container.tasks.findDetails(id)?.let { TaskDraft.of(it) } }
                ?: TaskDraft.blank(container.settings.current())
            val draft = saved.get<String>(DRAFT)?.let(TaskDraft::fromJson) ?: start ?: original
            saved[ORIGINAL] = original.toJson()
            drafts.value = original to draft
        }
    }

    fun change(block: (TaskDraft) -> TaskDraft) {
        val (original, draft) = drafts.value ?: return
        val changed = block(draft)
        saved[DRAFT] = changed.toJson()
        drafts.value = original to changed
    }

    /** Runs in the app's scope, so it is finished even though the screen closes right away. */
    fun save() {
        val (original, draft) = drafts.value ?: return
        if (!draft.isSavable) return
        container.scope.launch {
            if (taskId == null) {
                val fallback = TaskDraft.fallbackCategory(container.categories.all())
                val id = container.taskActions.create(draft, fallback)
                container.messages.show(container.confirmation(id))
            } else {
                container.taskActions.edit(taskId, original, draft)
                container.messages.show("Saved")
            }
        }
    }

    private companion object {
        const val ORIGINAL = "original"
        const val DRAFT = "draft"
    }
}

/** Tells the user when they will hear from this task: the answer to "did it get that right?". */
suspend fun AppContainer.confirmation(taskId: Long): String {
    val task = tasks.find(taskId) ?: return "Added"
    val due = task.due ?: return "Added without a reminder"
    return "Added for " + formats().slotInSentence(due, clock.today())
}
