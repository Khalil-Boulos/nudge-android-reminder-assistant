package com.nudge.app.reminders

import com.nudge.app.data.repository.AppliedChange
import com.nudge.app.data.repository.HabitRepository
import com.nudge.app.data.repository.TaskRepository
import com.nudge.app.data.settings.SettingsRepository
import com.nudge.app.domain.AppClock
import com.nudge.app.domain.model.AlertState
import com.nudge.app.domain.model.Habit
import com.nudge.app.domain.model.HabitWithEntries
import com.nudge.app.domain.model.LoggedTask
import com.nudge.app.domain.model.Schedule
import com.nudge.app.domain.model.Slot
import com.nudge.app.domain.model.Subtask
import com.nudge.app.domain.model.Task
import com.nudge.app.domain.model.TaskDetails
import com.nudge.app.domain.model.TaskStatus
import com.nudge.app.domain.reminder.AlertPlanner
import com.nudge.app.domain.task.TaskChange
import com.nudge.app.domain.task.TaskDraft
import com.nudge.app.domain.task.TaskLifecycle
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime

/**
 * Everything the user can do to a task, whether from the app, a notification or the full-screen alert.
 * Going through here guarantees that notifications and alarms always follow.
 */
class TaskActions(
    private val tasks: TaskRepository,
    private val settings: SettingsRepository,
    private val engine: ReminderEngine,
    private val notifier: ReminderNotifier,
    private val clock: AppClock,
) {
    suspend fun create(draft: Task, schedule: Schedule?, checklist: List<Subtask> = emptyList()): Long {
        val now = clock.now()
        val slot = schedule?.let { TaskLifecycle.initialSlot(it, it.startDate, clock.local()) }
        val task = draft.copy(schedule = schedule, slot = slot, due = slot, createdAt = now, updatedAt = now, alert = AlertState(scheduledAt = now))
        val id = tasks.create(task, checklist)
        engine.sync()
        return id
    }

    suspend fun create(draft: TaskDraft, fallbackCategory: Long): Long =
        create(draft.toNewTask(clock.now(), fallbackCategory), draft.schedule, draft.subtasks())

    /**
     * Saves the editor's changes. The schedule is only touched if the user touched it: renaming a weekly task
     * that was postponed to Tuesday evening must not turn it into a Tuesday-evening series.
     */
    suspend fun edit(id: Long, original: TaskDraft, edited: TaskDraft) {
        val now = clock.now()
        tasks.edit(id, edited.subtasks()) { current ->
            val updated = edited.applyTo(current, fallbackCategory = current.categoryId)
            val scheduled = if (edited.schedule == original.schedule) {
                TaskLifecycle.keepSchedule(current, updated, now, clock.zone())
            } else {
                TaskLifecycle.reschedule(updated, edited.schedule, now, clock.zone())
            }
            scheduled.copy(updatedAt = now)
        }
        // If it is still waiting it returns at once, silently and with its new text.
        notifier.cancelTask(id)
        engine.sync()
    }

    suspend fun complete(id: Long): AppliedChange? = apply(id) { TaskLifecycle.complete(it, clock.now(), clock.zone()) }

    suspend fun skip(id: Long): AppliedChange? = apply(id) { TaskLifecycle.skip(it, clock.now(), clock.zone()) }

    suspend fun postpone(id: Long, to: Slot): AppliedChange? = apply(id) { TaskLifecycle.postpone(it, to, clock.now(), clock.zone()) }

    private suspend fun apply(id: Long, change: (Task) -> TaskChange?): AppliedChange? {
        val applied = tasks.change(id) { if (it.isActive) change(it) else null }
        notifier.cancelTask(id)
        engine.sync()
        return applied
    }

    suspend fun undo(change: AppliedChange) {
        tasks.revert(change)
        engine.sync()
    }

    suspend fun undoAll(changes: List<AppliedChange>) {
        changes.forEach { tasks.revert(it) }
        engine.sync()
    }

    /** Stops the ringing without answering: the notification returns quietly, and follow-ups come as usual. */
    suspend fun silence(id: Long) {
        notifier.cancelTask(id)
        engine.sync()
    }

    /** @param minutes `null` uses the default from settings. */
    suspend fun snooze(id: Long, minutes: Int? = null) {
        val length = Duration.ofMinutes((minutes ?: settings.current().snoozeMinutes).toLong())
        tasks.updateAlert(id) { task -> TaskLifecycle.snooze(task, clock.now().plus(length)).alert }
        notifier.cancelTask(id)
        engine.sync()
    }

    /** Moves everything overdue to [date], keeping each task's time of day unless that has passed as well. */
    suspend fun moveOverdue(date: LocalDate): List<AppliedChange> {
        val now = clock.now()
        val overdue = tasks.scheduled().filter { AlertPlanner.isOverdue(it.due!!, now, clock.zone()) }
        val changes = overdue.mapNotNull { task ->
            val time = task.due?.time?.takeIf { date.atTime(it).isAfter(clock.local()) }
            tasks.change(task.id) { TaskLifecycle.postpone(it, Slot(date, time), now, clock.zone()) }.also { notifier.cancelTask(task.id) }
        }
        engine.sync()
        return changes
    }

    suspend fun delete(id: Long): TaskDetails? {
        val deleted = tasks.delete(id)
        notifier.cancelTask(id)
        engine.sync()
        return deleted
    }

    suspend fun restore(details: TaskDetails) {
        tasks.restore(details)
        engine.sync()
    }

    /** Takes back a completion or skip from the history: the occurrence is open again. */
    suspend fun reopen(logged: LoggedTask) {
        val now = clock.now()
        tasks.removeLogEntry(logged.entry.id)
        tasks.edit(logged.task.id) { task ->
            val slot = logged.entry.slot
            val isCurrent = task.isActive && (slot == null || task.slot == null || slot > task.slot)
            if (isCurrent) return@edit task
            // It counts as already announced, so reopening does not set off an alert this very second.
            task.copy(status = TaskStatus.ACTIVE, closedAt = null, slot = slot, due = slot, updatedAt = now, alert = AlertState(scheduledAt = now, lastAlertAt = now))
        }
        engine.sync()
    }

    /** Moves a repeating task's time of day, as suggested by an insight. */
    suspend fun changeTime(id: Long, time: LocalTime) {
        val task = tasks.find(id) ?: return
        val schedule = task.schedule ?: return
        val from = task.due?.date ?: schedule.startDate
        tasks.edit(id) { TaskLifecycle.reschedule(it, schedule.copy(startDate = from, times = listOf(time)), clock.now(), clock.zone()) }
        notifier.cancelTask(id)
        engine.sync()
    }
}

class HabitActions(
    private val habits: HabitRepository,
    private val settings: SettingsRepository,
    private val engine: ReminderEngine,
    private val notifier: ReminderNotifier,
    private val clock: AppClock,
) {
    suspend fun create(habit: Habit): Long {
        val now = clock.now()
        val id = habits.create(habit.copy(createdAt = now, startDate = clock.today(), alert = AlertState(scheduledAt = now)))
        engine.sync()
        return id
    }

    suspend fun edit(id: Long, change: (Habit) -> Habit) {
        val now = clock.now()
        habits.edit(id) { current ->
            val edited = change(current)
            val sameReminders = edited.reminderTimes == current.reminderTimes && edited.schedule == current.schedule
            if (sameReminders) edited else edited.copy(alert = AlertState(scheduledAt = now))
        }
        // As with tasks: if it is still waiting it returns at once, silently and with its new text.
        notifier.cancelHabit(id)
        engine.sync()
    }

    /** One more towards the goal of that day. */
    suspend fun checkIn(id: Long, date: LocalDate = clock.today()) {
        val habit = habits.find(id) ?: return
        setCount(id, date, habit.countOn(date) + 1)
    }

    suspend fun setCount(id: Long, date: LocalDate, count: Int) {
        val now = clock.now()
        var isAnswer = false
        habits.setCount(id, date, count) {
            isAnswer = it.remindedFor == date
            // Earlier reminders are settled. Otherwise taking back a check-in could set one off this very second.
            it.alert.copy(scheduledAt = now, isDismissed = it.alert.isDismissed || isAnswer)
        }
        if (isAnswer) notifier.cancelHabit(id)
        engine.sync()
    }

    suspend fun snooze(id: Long, minutes: Int? = null) {
        val length = Duration.ofMinutes((minutes ?: settings.current().snoozeMinutes).toLong())
        habits.updateAlert(id) { it.alert.copy(snoozedUntil = clock.now().plus(length)) }
        notifier.cancelHabit(id)
        engine.sync()
    }

    suspend fun setArchived(id: Long, isArchived: Boolean) {
        habits.edit(id) { it.copy(isArchived = isArchived, alert = AlertState(scheduledAt = clock.now())) }
        notifier.cancelHabit(id)
        engine.sync()
    }

    suspend fun delete(id: Long): HabitWithEntries? {
        val deleted = habits.delete(id)
        notifier.cancelHabit(id)
        engine.sync()
        return deleted
    }

    suspend fun restore(habit: HabitWithEntries) {
        habits.restore(habit)
        engine.sync()
    }
}
