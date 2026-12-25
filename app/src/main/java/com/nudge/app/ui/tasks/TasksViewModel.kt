package com.nudge.app.ui.tasks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nudge.app.di.AppContainer
import com.nudge.app.domain.model.Category
import com.nudge.app.domain.model.TaskWithSubtasks
import com.nudge.app.ui.common.TaskInteractions
import com.nudge.app.ui.common.minutes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.time.LocalDateTime

data class TasksState(
    val now: LocalDateTime,
    val snoozeMinutes: Int,
    val view: TaskView,
    val filter: TaskFilter,
    val isSearching: Boolean,
    val counts: Map<TaskView, Int>,
    val sections: List<TaskSection>,
    val categories: List<Category>,
)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class TasksViewModel(private val container: AppContainer) : ViewModel() {

    val tasks = TaskInteractions(container)

    private val view = MutableStateFlow(TaskView.TODAY)
    private val filter = MutableStateFlow(TaskFilter())
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private class Choices(val view: TaskView, val filter: TaskFilter, val found: List<TaskWithSubtasks>?)

    /** `null` while nothing is being searched for. */
    private val found = _query.map { it.trim() }.distinctUntilChanged().debounce { if (it.isEmpty()) 0L else 120L }
        .flatMapLatest { text -> if (text.isEmpty()) flowOf(null) else container.tasks.search(text) }

    private val choices = combine(view, filter, found, ::Choices)

    val state: StateFlow<TasksState?> = combine(
        container.tasks.activeTasks, container.tasks.closed(COMPLETED_SHOWN), container.categories.categories,
        combine(container.settings.settings, container.clock.minutes(), ::Pair), choices,
    ) { active, closed, categories, (settings, now), choices ->
        val zone = container.clock.zone()
        val lists = TaskLists(active, closed, choices.filter, now, zone)
        TasksState(
            now = now.atZone(zone).toLocalDateTime(),
            snoozeMinutes = settings.snoozeMinutes,
            view = choices.view,
            filter = choices.filter,
            isSearching = choices.found != null,
            counts = lists.counts(),
            sections = choices.found?.let { TaskLists.search(it, choices.filter, now, zone) } ?: lists.sections(choices.view),
            categories = categories,
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun show(view: TaskView) {
        _query.value = ""
        this.view.value = view
    }

    fun search(text: String) {
        _query.value = text
    }

    fun setFilter(change: (TaskFilter) -> TaskFilter) = filter.update(change)

    private companion object {
        /** Plenty to look back on; older entries stay reachable through search and the calendar. */
        const val COMPLETED_SHOWN = 300
    }
}
