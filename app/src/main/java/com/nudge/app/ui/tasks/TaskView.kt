package com.nudge.app.ui.tasks

import com.nudge.app.domain.model.LoggedTask
import com.nudge.app.domain.model.Outcome
import com.nudge.app.domain.model.Priority
import com.nudge.app.domain.model.Slot
import com.nudge.app.domain.model.Task
import com.nudge.app.domain.model.TaskStatus
import com.nudge.app.domain.model.TaskWithSubtasks
import com.nudge.app.domain.task.Agenda
import com.nudge.app.domain.task.AgendaItem
import com.nudge.app.domain.task.AgendaState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** The ways to look at the task list. */
enum class TaskView(val label: String) { TODAY("Today"), UPCOMING("Upcoming"), OVERDUE("Overdue"), COMPLETED("Completed"), ALL("All") }

enum class TaskSort(val label: String) { DATE("Due date"), PRIORITY("Priority"), TITLE("Name"), NEWEST("Recently added") }

data class TaskFilter(val categories: Set<Long> = emptySet(), val priorities: Set<Priority> = emptySet(), val sort: TaskSort = TaskSort.DATE) {
    val isActive: Boolean get() = categories.isNotEmpty() || priorities.isNotEmpty()

    fun allows(task: Task) =
        (categories.isEmpty() || task.categoryId in categories) && (priorities.isEmpty() || task.priority in priorities)
}

sealed interface SectionTitle {
    data object Overdue : SectionTitle
    data object Anytime : SectionTitle
    data object Open : SectionTitle
    data object Finished : SectionTitle

    /** One day; upcoming days also say how far away they are. */
    data class Day(val date: LocalDate) : SectionTitle

    /** No header at all, for lists sorted by something other than the date. */
    data object None : SectionTitle
}

data class TaskSection(val title: SectionTitle, val items: List<AgendaItem>)

/** Turns tasks and history into the lists the user sees. Pure, so every view can be tested without a screen. */
class TaskLists(
    private val active: List<TaskWithSubtasks>,
    private val closed: List<LoggedTask>,
    private val filter: TaskFilter,
    private val now: Instant,
    private val zone: ZoneId,
) {
    private val today: LocalDate = now.atZone(zone).toLocalDate()
    private val open: List<AgendaItem> = active.filter { filter.allows(it.task) }.map { Agenda.open(it, now, zone) }
    private val finished: List<AgendaItem> = closed.filter { filter.allows(it.task) }.mapNotNull(::finishedItem)

    private val overdue = open.filter { it.isOverdue }
    private val dueToday = open.filter { it.task.due?.date == today && !it.isOverdue }
    private val upcoming = open.filter { it.task.due != null && it.slot.date > today }
    private val anytime = open.filter { it.task.due == null }

    fun counts(): Map<TaskView, Int> = mapOf(
        TaskView.TODAY to overdue.size + dueToday.size, TaskView.UPCOMING to upcoming.size, TaskView.OVERDUE to overdue.size, TaskView.ALL to open.size,
    )

    fun sections(view: TaskView): List<TaskSection> = when (view) {
        TaskView.TODAY -> listOf(TaskSection(SectionTitle.Overdue, sorted(overdue)), TaskSection(SectionTitle.Day(today), sorted(dueToday)))
        TaskView.UPCOMING -> byDay(upcoming)
        TaskView.OVERDUE -> listOf(TaskSection(SectionTitle.None, sorted(overdue)))
        TaskView.COMPLETED -> finished.groupBy { it.entry!!.localDate }.map { (day, items) -> TaskSection(SectionTitle.Day(day), items) }
        TaskView.ALL ->
            if (filter.sort == TaskSort.DATE) {
                listOf(TaskSection(SectionTitle.Overdue, sorted(overdue)), TaskSection(SectionTitle.Day(today), sorted(dueToday))) +
                    byDay(upcoming) + TaskSection(SectionTitle.Anytime, anytime.sortedByDescending { it.task.priority })
            } else {
                listOf(TaskSection(SectionTitle.None, sorted(open)))
            }
    }.filter { it.items.isNotEmpty() }

    private fun byDay(items: List<AgendaItem>): List<TaskSection> =
        if (filter.sort == TaskSort.DATE) {
            items.sortedWith(Agenda.ORDER).groupBy { it.slot.date }.map { (day, list) -> TaskSection(SectionTitle.Day(day), list) }
        } else {
            listOf(TaskSection(SectionTitle.None, sorted(items)))
        }

    private fun sorted(items: List<AgendaItem>): List<AgendaItem> = when (filter.sort) {
        TaskSort.DATE -> items.sortedWith(Agenda.ORDER)
        TaskSort.PRIORITY -> items.sortedWith(compareByDescending<AgendaItem> { it.task.priority }.then(Agenda.ORDER))
        TaskSort.TITLE -> items.sortedBy { it.task.title.lowercase() }
        TaskSort.NEWEST -> items.sortedByDescending { it.task.createdAt }
    }

    /** Listed under the day it was finished, whenever it had been due. */
    private fun finishedItem(logged: LoggedTask): AgendaItem? {
        val state = when (logged.entry.outcome) {
            Outcome.COMPLETED -> AgendaState.DONE
            Outcome.SKIPPED -> AgendaState.SKIPPED
            else -> return null
        }
        val at = logged.entry.at.atZone(zone)
        return AgendaItem(logged.task, Slot(logged.entry.localDate, at.toLocalTime().withSecond(0).withNano(0)), state, entry = logged.entry)
    }

    companion object {
        /** Search looks everywhere: open tasks first, then finished ones. */
        fun search(results: List<TaskWithSubtasks>, filter: TaskFilter, now: Instant, zone: ZoneId): List<TaskSection> {
            val (open, closed) = results.filter { filter.allows(it.task) }.partition { it.task.isActive }
            return listOf(
                TaskSection(SectionTitle.Open, open.map { Agenda.open(it, now, zone) }),
                TaskSection(SectionTitle.Finished, closed.map { closedItem(it, zone) }.sortedByDescending { it.slot }),
            ).filter { it.items.isNotEmpty() }
        }

        private fun closedItem(found: TaskWithSubtasks, zone: ZoneId): AgendaItem {
            val task = found.task
            val at = (task.closedAt ?: task.updatedAt).atZone(zone)
            val state = if (task.status == TaskStatus.SKIPPED) AgendaState.SKIPPED else AgendaState.DONE
            return AgendaItem(
                task, Slot(at.toLocalDate(), at.toLocalTime().withSecond(0).withNano(0)), state,
                subtasksDone = found.doneCount, subtaskCount = found.subtasks.size, noteCount = found.noteCount,
            )
        }
    }
}
