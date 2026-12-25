package com.nudge.app.domain.task

import com.nudge.app.domain.model.LogEntry
import com.nudge.app.domain.model.LoggedTask
import com.nudge.app.domain.model.Outcome
import com.nudge.app.domain.model.Slot
import com.nudge.app.domain.model.Task
import com.nudge.app.domain.model.TaskWithSubtasks
import com.nudge.app.domain.reminder.AlertPlanner
import com.nudge.app.domain.schedule.ScheduleEngine
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

enum class AgendaState {
    /** The occurrence that can be acted on now. */
    OPEN,

    /** A later occurrence of a repeating task; it becomes [OPEN] once the one before it is dealt with. */
    PLANNED,
    DONE, SKIPPED, MISSED,
}

/** One line in a day's schedule. */
data class AgendaItem(
    val task: Task,
    val slot: Slot,
    val state: AgendaState,
    val isOverdue: Boolean = false,
    val subtasksDone: Int = 0,
    val subtaskCount: Int = 0,
    val noteCount: Int = 0,
    val entry: LogEntry? = null,
) {
    /** Stable across recompositions and unique even when one task appears several times a day. */
    val key: String get() = "${task.id}/${slot.date}/${slot.time}/$state/${entry?.id ?: 0}"
    val isClosed: Boolean get() = state != AgendaState.OPEN && state != AgendaState.PLANNED
}

/** Lays tasks out on days: open and upcoming occurrences from the schedule, past ones from history. */
object Agenda {

    fun build(
        active: List<TaskWithSubtasks>,
        history: List<LoggedTask>,
        from: LocalDate,
        to: LocalDate,
        now: Instant,
        zone: ZoneId,
    ): Map<LocalDate, List<AgendaItem>> {
        val items = active.flatMap { occurrences(it, from, to, now, zone) } + history.mapNotNull { closed(it, from, to) }
        return items.sortedWith(ORDER).groupBy { it.slot.date }
    }

    private fun occurrences(
        entry: TaskWithSubtasks,
        from: LocalDate,
        to: LocalDate,
        now: Instant,
        zone: ZoneId,
    ): List<AgendaItem> {
        val task = entry.task
        val due = task.due ?: return emptyList()
        val items = mutableListOf<AgendaItem>()
        if (due.date in from..to) items += open(entry, now, zone)
        val schedule = task.schedule ?: return items
        var slot = task.slot ?: return items
        // Jump straight to the requested range instead of walking years of a daily task.
        if (slot.date < from.minusDays(1)) slot = Slot(from.minusDays(1), schedule.times.maxOrNull())
        while (true) {
            slot = ScheduleEngine.nextSlot(schedule, slot) ?: break
            if (slot.date > to) break
            if (slot.date >= from && slot > (task.slot)) items += AgendaItem(task, slot, AgendaState.PLANNED)
        }
        return items
    }

    fun open(entry: TaskWithSubtasks, now: Instant, zone: ZoneId): AgendaItem {
        val due = entry.task.due ?: Slot(LocalDate.MAX)
        return AgendaItem(
            task = entry.task,
            slot = due,
            state = AgendaState.OPEN,
            isOverdue = entry.task.due != null && AlertPlanner.isOverdue(due, now, zone),
            subtasksDone = entry.doneCount,
            subtaskCount = entry.subtasks.size,
            noteCount = entry.noteCount,
        )
    }

    /** Finished work belongs to the day it was done; skipped and missed occurrences to the day they were due. */
    private fun closed(logged: LoggedTask, from: LocalDate, to: LocalDate): AgendaItem? {
        val entry = logged.entry
        val state = when (entry.outcome) {
            Outcome.COMPLETED -> AgendaState.DONE
            Outcome.SKIPPED -> AgendaState.SKIPPED
            Outcome.MISSED -> AgendaState.MISSED
            Outcome.POSTPONED -> return null
        }
        val slot = when {
            state == AgendaState.DONE -> Slot(entry.localDate, entry.slot?.time)
            else -> entry.slot ?: Slot(entry.localDate)
        }
        return if (slot.date in from..to) AgendaItem(logged.task, slot, state, entry = entry) else null
    }

    /** By time, with all-day items first, then by how much they matter. */
    val ORDER: Comparator<AgendaItem> = compareBy<AgendaItem> { it.slot.startsAt }
        .thenByDescending { it.task.priority }
        .thenBy { it.task.title.lowercase() }
        .thenBy { it.task.id }
}

/** The numbers on the dashboard. Every task counts exactly once, so they always add up. */
data class DaySummary(val remaining: Int, val completed: Int, val overdue: Int) {
    val total: Int get() = remaining + completed + overdue
    val progress: Float get() = if (total == 0) 0f else completed.toFloat() / total
    val isAllDone: Boolean get() = total > 0 && completed == total
}
