package com.nudge.app.domain.task

import com.nudge.app.domain.model.AlertState
import com.nudge.app.domain.model.LogEntry
import com.nudge.app.domain.model.Outcome
import com.nudge.app.domain.model.Schedule
import com.nudge.app.domain.model.Slot
import com.nudge.app.domain.model.Task
import com.nudge.app.domain.model.TaskStatus
import com.nudge.app.domain.reminder.AlertPlanner
import com.nudge.app.domain.reminder.AlertPolicy
import com.nudge.app.domain.schedule.ScheduleEngine
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** The result of something happening to a task: its new state plus the history to record. */
data class TaskChange(
    val task: Task,
    val log: List<LogEntry>,
    /** A new occurrence starts with an unticked checklist. */
    val resetChecklist: Boolean = false,
)

/** Every state change a task can go through, as pure functions. */
object TaskLifecycle {

    /** Keeps a long absence from flooding the history of a many-times-a-day task. */
    private const val MAX_MISSED_LOGGED = 100

    fun complete(task: Task, now: Instant, zone: ZoneId): TaskChange = close(task, Outcome.COMPLETED, now, zone)

    /** Lets one occurrence go. A one-off task is closed as skipped. */
    fun skip(task: Task, now: Instant, zone: ZoneId): TaskChange = close(task, Outcome.SKIPPED, now, zone)

    private fun close(task: Task, outcome: Outcome, now: Instant, zone: ZoneId): TaskChange {
        val entry = entry(task, task.slot, outcome, now, zone)
        val next = nextSlot(task)
        val updated = if (next != null) {
            task.startOccurrence(next, scheduledAt = now).copy(updatedAt = now)
        } else {
            task.copy(
                status = if (outcome == Outcome.COMPLETED) TaskStatus.COMPLETED else TaskStatus.SKIPPED,
                closedAt = now,
                updatedAt = now,
                alert = task.alert.copy(snoozedUntil = null, nextAlertAt = null),
            )
        }
        return TaskChange(updated, listOf(entry), resetChecklist = next != null)
    }

    /**
     * Moves the current occurrence to [to]. The series itself keeps its rhythm: a weekly Sunday task moved
     * to Tuesday is due next on the following Sunday. Moving a daily task three days ahead means "leave me
     * alone until then", so the occurrences in between are absorbed rather than reported as missed.
     */
    fun postpone(task: Task, to: Slot, now: Instant, zone: ZoneId): TaskChange {
        val entry = entry(task, task.slot, Outcome.POSTPONED, now, zone)
        val schedule = task.schedule
        val isSingle = schedule == null || (schedule.recurrence == null && schedule.times.size <= 1)
        val moved = if (isSingle) {
            task.copy(schedule = Schedule(to.date, listOfNotNull(to.time)), slot = to, due = to)
        } else {
            val slot = generateSequence(task.slot) { ScheduleEngine.nextSlot(schedule, it) }
                .takeWhile { it == task.slot || it <= to }.last()
            task.copy(slot = slot, due = to)
        }
        return TaskChange(
            moved.copy(postponeCount = task.postponeCount + 1, updatedAt = now, alert = AlertState(scheduledAt = now)),
            listOf(entry),
        )
    }

    /** Silences the reminder until [until]; the due time does not change. */
    fun snooze(task: Task, until: Instant): Task =
        task.copy(alert = task.alert.copy(snoozedUntil = until, nextAlertAt = until))

    /**
     * Moves a repeating task on to the occurrence that has since taken over, logging the ignored ones as
     * missed. Returns `null` when the current occurrence still stands.
     */
    fun rollForward(task: Task, policy: AlertPolicy, now: Instant, zone: ZoneId): TaskChange? {
        val schedule = task.schedule
        if (!task.isActive || schedule == null || task.slot == null || task.due == null) return null
        if (schedule.recurrence == null && schedule.times.size <= 1) return null

        val missed = mutableListOf<Slot>()
        var slot: Slot = task.slot
        var due: Slot = task.due
        var takenOverAt: Instant? = null
        while (true) {
            val next = ScheduleEngine.nextSlot(schedule, slot) ?: break
            val takeover = AlertPlanner.takesOverAt(next, due, task, policy, zone)
            if (takeover > now) break
            missed += slot
            slot = next
            due = next
            takenOverAt = takeover
        }
        if (takenOverAt == null) return null
        // Dated just before the takeover, so an alert that falls exactly on it is still ahead.
        return TaskChange(
            task = task.startOccurrence(slot, scheduledAt = takenOverAt.minusMillis(1)),
            log = missed.takeLast(MAX_MISSED_LOGGED).map { entry(task, it, Outcome.MISSED, now, zone) },
            resetChecklist = true,
        )
    }

    /** Applies an edited schedule, keeping the series' anchor and alert state when nothing relevant changed. */
    fun reschedule(task: Task, edited: Schedule?, now: Instant, zone: ZoneId): Task {
        if (edited == null) {
            return if (task.schedule == null) task else task.copy(schedule = null, slot = null, due = null, alert = AlertState(now))
        }
        val current = task.schedule
        val sameDay = task.due?.date == edited.startDate
        val sameRule = current?.recurrence == edited.recurrence
        if (current != null && sameDay && sameRule && current.times.sorted() == edited.times.sorted()) return task
        // Only the time of day changed: keep the original start so "every 2 weeks" keeps its phase.
        val schedule = if (current?.recurrence != null && sameDay && sameRule) edited.copy(startDate = current.startDate) else edited
        val slot = initialSlot(schedule, edited.startDate, now.atZone(zone).toLocalDateTime())
        return task.copy(schedule = schedule, slot = slot, due = slot, postponeCount = 0, alert = AlertState(scheduledAt = now))
    }

    /**
     * For edits that leave the schedule alone. Newly added heads-ups only count from now on; otherwise "1 hour
     * before", added half an hour before, would go off the moment the user saves.
     */
    fun keepSchedule(before: Task, edited: Task, now: Instant, zone: ZoneId): Task {
        val due = edited.due ?: return edited
        val isStartingToday = due.time == null && due.date == now.atZone(zone).toLocalDate()
        if (before.leadMinutes == edited.leadMinutes || isStartingToday || AlertPlanner.isOverdue(due, now, zone)) return edited
        return edited.copy(alert = edited.alert.copy(scheduledAt = now))
    }

    /** The occurrence a freshly created or edited schedule begins with. */
    fun initialSlot(schedule: Schedule, from: LocalDate, now: LocalDateTime): Slot? =
        ScheduleEngine.slotAtOrAfter(schedule, maxOf(now, from.atStartOfDay()))
            ?: ScheduleEngine.slotsOn(schedule, from).lastOrNull()
            ?: ScheduleEngine.firstSlot(schedule)

    private fun nextSlot(task: Task): Slot? {
        val schedule = task.schedule ?: return null
        return ScheduleEngine.nextSlot(schedule, task.slot ?: return null)
    }

    private fun Task.startOccurrence(slot: Slot, scheduledAt: Instant) =
        copy(slot = slot, due = slot, postponeCount = 0, alert = AlertState(scheduledAt = scheduledAt))

    private fun entry(task: Task, slot: Slot?, outcome: Outcome, now: Instant, zone: ZoneId) =
        LogEntry(taskId = task.id, slot = slot, outcome = outcome, at = now, localDate = now.atZone(zone).toLocalDate())
}
