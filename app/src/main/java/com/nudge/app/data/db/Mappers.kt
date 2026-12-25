package com.nudge.app.data.db

import com.nudge.app.domain.model.AlertState
import com.nudge.app.domain.model.Category
import com.nudge.app.domain.model.Habit
import com.nudge.app.domain.model.HabitEntry
import com.nudge.app.domain.model.HabitSchedule
import com.nudge.app.domain.model.HabitWithEntries
import com.nudge.app.domain.model.LogEntry
import com.nudge.app.domain.model.LoggedTask
import com.nudge.app.domain.model.MonthlyMode
import com.nudge.app.domain.model.Recurrence
import com.nudge.app.domain.model.Schedule
import com.nudge.app.domain.model.Slot
import com.nudge.app.domain.model.Subtask
import com.nudge.app.domain.model.Task
import com.nudge.app.domain.model.TaskDetails
import com.nudge.app.domain.model.TaskNote
import com.nudge.app.domain.model.TaskWithSubtasks

fun CategoryEntity.toModel() = Category(id, name, color, icon, position, isBuiltIn)
fun Category.toEntity() = CategoryEntity(id, name, color, icon, position, isBuiltIn)

private fun AlertColumns.toModel() = AlertState(scheduledAt, lastAlertAt, repeatCount, snoozedUntil, nextAlertAt, isDismissed)
private fun AlertState.toColumns() = AlertColumns(scheduledAt, lastAlertAt, repeatCount, snoozedUntil, nextAlertAt, isDismissed)

fun TaskEntity.toModel() = Task(
    id = id,
    title = title,
    description = description,
    categoryId = categoryId,
    priority = priority,
    schedule = startDate?.let { start ->
        val rule = repeatUnit?.let { Recurrence(it, repeatInterval.coerceAtLeast(1), repeatDays, monthlyMode, repeatUntil) }
        Schedule(start, times, rule)
    },
    slot = slotDate?.let { Slot(it, slotTime) },
    due = dueDate?.let { Slot(it, dueTime) },
    leadMinutes = leadMinutes,
    repeatMinutes = repeatMinutes,
    sound = sound,
    vibration = vibration,
    status = status,
    postponeCount = postponeCount,
    createdAt = createdAt,
    updatedAt = updatedAt,
    closedAt = closedAt,
    alert = alert.toModel(),
)

fun Task.toEntity() = TaskEntity(
    id = id,
    title = title,
    description = description,
    categoryId = categoryId,
    priority = priority,
    startDate = schedule?.startDate,
    times = schedule?.times.orEmpty().sorted(),
    repeatUnit = schedule?.recurrence?.unit,
    repeatInterval = schedule?.recurrence?.interval ?: 1,
    repeatDays = schedule?.recurrence?.daysOfWeek.orEmpty(),
    monthlyMode = schedule?.recurrence?.monthlyMode ?: MonthlyMode.DAY_OF_MONTH,
    repeatUntil = schedule?.recurrence?.until,
    slotDate = slot?.date,
    slotTime = slot?.time,
    dueDate = due?.date,
    dueTime = due?.time,
    leadMinutes = leadMinutes,
    repeatMinutes = repeatMinutes,
    sound = sound,
    vibration = vibration,
    status = status,
    postponeCount = postponeCount,
    createdAt = createdAt,
    updatedAt = updatedAt,
    closedAt = closedAt,
    alert = alert.toColumns(),
)

fun SubtaskEntity.toModel() = Subtask(id, taskId, title, isDone, position)
fun Subtask.toEntity() = SubtaskEntity(id, taskId, title, isDone, position)
fun NoteEntity.toModel() = TaskNote(id, taskId, text, createdAt)
fun TaskNote.toEntity() = NoteEntity(id, taskId, text, createdAt)
fun LogEntity.toModel() = LogEntry(id, taskId, slotDate?.let { Slot(it, slotTime) }, outcome, at, localDate)
fun LogEntry.toEntity() = LogEntity(id, taskId, slot?.date, slot?.time, outcome, at, localDate)

private val SUBTASK_ORDER = compareBy<SubtaskEntity>({ it.position }, { it.id })

fun TaskListRow.toModel() = TaskWithSubtasks(task.toModel(), subtasks.sortedWith(SUBTASK_ORDER).map { it.toModel() }, noteCount)

fun TaskDetailsRow.toModel() = TaskDetails(
    task = task.toModel(),
    subtasks = subtasks.sortedWith(SUBTASK_ORDER).map { it.toModel() },
    notes = notes.sortedByDescending { it.createdAt }.map { it.toModel() },
    log = log.sortedWith(compareByDescending<LogEntity> { it.at }.thenByDescending { it.id }).map { it.toModel() },
)

fun LoggedTaskRow.toModel() = LoggedTask(entry.toModel(), task.toModel())

fun HabitEntity.toModel() = Habit(
    id = id,
    name = name,
    icon = icon,
    color = color,
    schedule = when (scheduleType) {
        HabitScheduleType.DAILY -> HabitSchedule.Daily
        HabitScheduleType.ON_DAYS -> if (scheduleDays.isEmpty()) HabitSchedule.Daily else HabitSchedule.OnDays(scheduleDays)
        HabitScheduleType.TIMES_PER_WEEK -> HabitSchedule.TimesPerWeek(scheduleCount.coerceIn(1, 7))
        HabitScheduleType.EVERY_N_DAYS -> HabitSchedule.EveryNDays(scheduleCount.coerceAtLeast(1))
    },
    target = target.coerceAtLeast(1),
    unit = unit,
    reminderTimes = reminderTimes,
    startDate = startDate,
    position = position,
    isArchived = isArchived,
    createdAt = createdAt,
    alert = alert.toModel(),
    remindedFor = remindedFor,
)

fun Habit.toEntity(): HabitEntity {
    val schedule = schedule
    return HabitEntity(
        id = id,
        name = name,
        icon = icon,
        color = color,
        scheduleType = when (schedule) {
            HabitSchedule.Daily -> HabitScheduleType.DAILY
            is HabitSchedule.OnDays -> HabitScheduleType.ON_DAYS
            is HabitSchedule.TimesPerWeek -> HabitScheduleType.TIMES_PER_WEEK
            is HabitSchedule.EveryNDays -> HabitScheduleType.EVERY_N_DAYS
        },
        scheduleDays = (schedule as? HabitSchedule.OnDays)?.days.orEmpty(),
        scheduleCount = when (schedule) {
            is HabitSchedule.TimesPerWeek -> schedule.times
            is HabitSchedule.EveryNDays -> schedule.interval
            else -> 1
        },
        target = target,
        unit = unit,
        reminderTimes = reminderTimes.sorted(),
        startDate = startDate,
        position = position,
        isArchived = isArchived,
        createdAt = createdAt,
        alert = alert.toColumns(),
        remindedFor = remindedFor,
    )
}

fun HabitEntryEntity.toModel() = HabitEntry(habitId, date, count)
fun HabitEntry.toEntity() = HabitEntryEntity(habitId, date, count)
fun HabitRow.toModel() = HabitWithEntries(habit.toModel(), entries.map { it.toModel() }.sortedBy { it.date })
