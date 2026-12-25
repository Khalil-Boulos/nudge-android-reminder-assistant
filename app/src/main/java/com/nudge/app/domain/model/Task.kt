package com.nudge.app.domain.model

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/** Priority is behaviour, not just a label: it decides how loudly and how often Nudge follows up. */
enum class Priority { LOW, MEDIUM, HIGH, URGENT }

enum class TaskStatus { ACTIVE, COMPLETED, SKIPPED }

/** What happened to a single occurrence of a task. */
enum class Outcome { COMPLETED, SKIPPED, MISSED, POSTPONED }

/**
 * A reminder the user wants to act on.
 *
 * Dates and times are deliberately zone-less ("7 PM" means 7 PM wherever the phone is). They are only
 * turned into an [Instant] at the moment an alarm is planned, which is what keeps reminders correct
 * across time-zone travel and daylight-saving changes.
 *
 * A repeating task has exactly one live occurrence at a time: [slot] is where that occurrence sits in the
 * schedule, [due] is when it is actually due (they differ once the user postpones it).
 */
data class Task(
    val id: Long = 0,
    val title: String,
    val description: String = "",
    val categoryId: Long,
    val priority: Priority = Priority.MEDIUM,
    /** `null` for "anytime" tasks that have no date. */
    val schedule: Schedule? = null,
    val slot: Slot? = null,
    val due: Slot? = null,
    /** Heads-up alerts, in minutes before the due time. */
    val leadMinutes: List<Int> = emptyList(),
    /** Follow-up interval in minutes: `null` uses the priority default, `0` means never repeat. */
    val repeatMinutes: Int? = null,
    /** Notification sound: `null` uses the priority default. See [SoundChoice]. */
    val sound: String? = null,
    val vibration: VibrationStyle? = null,
    val status: TaskStatus = TaskStatus.ACTIVE,
    val postponeCount: Int = 0,
    val createdAt: Instant,
    val updatedAt: Instant = createdAt,
    val closedAt: Instant? = null,
    val alert: AlertState = AlertState(scheduledAt = createdAt),
) {
    val isActive: Boolean get() = status == TaskStatus.ACTIVE
    val isRepeating: Boolean get() = schedule?.recurrence != null
    val isAllDay: Boolean get() = due != null && due.time == null
}

/** Everything the reminder engine needs to remember between process deaths and reboots. */
data class AlertState(
    /** When the current occurrence was set up (created, edited, postponed or advanced). */
    val scheduledAt: Instant,
    val lastAlertAt: Instant? = null,
    /** Follow-ups sent for the current occurrence since it became due. */
    val repeatCount: Int = 0,
    val snoozedUntil: Instant? = null,
    /** Cached result of the planner, so the next alarm can be found with a single query. */
    val nextAlertAt: Instant? = null,
    /** The user swiped the notification away. It stays away until the next alert. */
    val isDismissed: Boolean = false,
) {
    /** The user has been alerted and has neither answered nor swiped the notification away. */
    val belongsOnScreen: Boolean get() = lastAlertAt != null && snoozedUntil == null && !isDismissed
}

data class Subtask(
    val id: Long = 0,
    val taskId: Long = 0,
    val title: String,
    val isDone: Boolean = false,
    val position: Int = 0,
)

data class TaskNote(
    val id: Long = 0,
    val taskId: Long,
    val text: String,
    val createdAt: Instant,
)

/** One line of a task's history. */
data class LogEntry(
    val id: Long = 0,
    val taskId: Long,
    val slot: Slot?,
    val outcome: Outcome,
    val at: Instant,
    /** The user's local calendar day when this happened; "completed today" must not shift with the zone. */
    val localDate: LocalDate,
)

/** A task together with its checklist, as lists and cards need it. */
data class TaskWithSubtasks(val task: Task, val subtasks: List<Subtask>, val noteCount: Int = 0) {
    val doneCount: Int get() = subtasks.count { it.isDone }
}

/** The whole aggregate. Also what Undo restores after a delete. */
data class TaskDetails(
    val task: Task,
    val subtasks: List<Subtask>,
    val notes: List<TaskNote>,
    val log: List<LogEntry>,
)

/** A history entry joined with the task it belongs to, for the Completed list and the calendar. */
data class LoggedTask(val entry: LogEntry, val task: Task)

data class Category(
    val id: Long = 0,
    val name: String,
    val color: CategoryColor,
    val icon: String,
    val position: Int = 0,
    val isBuiltIn: Boolean = false,
)

/** Stored by name; the theme maps each one to a tone that works in light and dark. */
enum class CategoryColor { BLUE, TEAL, GREEN, OLIVE, AMBER, ORANGE, ROSE, PLUM, VIOLET, SLATE }

enum class VibrationStyle { OFF, SHORT, DOUBLE, LONG, INSISTENT }

/**
 * Sound references are plain strings so they survive backup and restore:
 * `silent`, `system`, `nudge:<name>` for the bundled sounds, or a `content://` URI the user picked.
 */
object SoundChoice {
    const val SILENT = "silent"
    const val SYSTEM = "system"
    const val BUNDLED_PREFIX = "nudge:"
}

/** Times are minute-precise; seconds would only ever cause off-by-one comparisons. */
fun LocalTime.toMinutePrecision(): LocalTime = LocalTime.of(hour, minute)
