package com.nudge.app.reminders

import com.nudge.app.domain.model.HabitWithEntries
import com.nudge.app.domain.model.Task
import com.nudge.app.domain.reminder.AlertKind
import com.nudge.app.domain.settings.Settings
import java.time.LocalDate

/** Shows reminders. A task or habit owns exactly one notification, so showing it again replaces the old one. */
interface ReminderNotifier {
    fun showTask(alert: TaskAlert, settings: Settings)
    fun showHabit(alert: HabitAlert, settings: Settings)
    fun showBriefing(briefing: Briefing, settings: Settings)

    /** Looks and sounds like a reminder with high priority, but belongs to nothing. */
    fun showTest(settings: Settings)

    /** The tasks and habits whose reminders are on screen right now. */
    fun visibleTasks(): Map<Long, Presence>
    fun visibleHabits(): Map<Long, Presence>
    fun cancelTask(id: Long)
    fun cancelHabit(id: Long)
    fun cancelAll()

    /** Adds, updates or removes the group header once all individual reminders are in place. */
    fun updateSummary(settings: Settings)
}

data class TaskAlert(
    val task: Task,
    val kind: AlertKind,
    val categoryName: String?,
    val checklist: List<Pair<String, Boolean>> = emptyList(),
    /** False when putting back a notification the user has already heard, for example after a restart. */
    val isLoud: Boolean = true,
    /** Repeats its sound until the user reacts. */
    val keepsRinging: Boolean = false,
)

/** @param day What the reminder is about, and what an answer to it counts for. That day may be over. */
data class HabitAlert(val habit: HabitWithEntries, val day: LocalDate, val isLoud: Boolean = true)

/** The state of a reminder on screen. */
enum class Presence {
    QUIET,
    RINGING,

    /** Shown on an earlier day, so what it calls "today" no longer is. */
    OUTDATED,
}

data class Briefing(val kind: Kind, val title: String, val summary: String, val lines: List<String>) {
    enum class Kind { MORNING, EVENING }
}
