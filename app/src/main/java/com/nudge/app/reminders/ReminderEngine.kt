package com.nudge.app.reminders

import android.util.Log
import com.nudge.app.data.repository.CategoryRepository
import com.nudge.app.data.repository.HabitRepository
import com.nudge.app.data.repository.TaskRepository
import com.nudge.app.data.settings.SettingsRepository
import com.nudge.app.domain.AppClock
import com.nudge.app.domain.habit.HabitReminderPlanner
import com.nudge.app.domain.habit.HabitStats
import com.nudge.app.domain.model.AlertState
import com.nudge.app.domain.model.HabitWithEntries
import com.nudge.app.domain.model.Priority
import com.nudge.app.domain.model.Task
import com.nudge.app.domain.reminder.AlertKind
import com.nudge.app.domain.reminder.AlertPlanner
import com.nudge.app.domain.reminder.PlannedAlert
import com.nudge.app.domain.schedule.ScheduleEngine
import com.nudge.app.domain.settings.Settings
import com.nudge.app.domain.task.TaskLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/**
 * The heart of Nudge. [sync] looks at everything that can alert, delivers whatever is due, and sets one
 * alarm for whatever comes next.
 *
 * The notifications follow from the database, just like the alarm. A reminder that waits for an answer is on screen,
 * unless the user swiped it away, and one that has been answered is not. Restarts and updates clear an app's
 * notifications, and an answer may come at the very moment a reminder is being shown, so every sync quietly puts back
 * what is missing and removes what has been dealt with.
 *
 * It is safe to call at any time and from anywhere: after an alarm, a reboot, a clock or time-zone change,
 * an edit, or just to be sure. What has been delivered is recorded per task, so running it twice never
 * alerts twice, and running it late still delivers what was missed.
 */
class ReminderEngine(
    private val tasks: TaskRepository,
    private val habits: HabitRepository,
    private val categories: CategoryRepository,
    private val settings: SettingsRepository,
    private val alarms: AlarmScheduler,
    private val notifier: ReminderNotifier,
    private val lockedReminders: LockedReminders,
    private val clock: AppClock,
    private val briefings: BriefingWriter = BriefingWriter(clock),
    private val report: (String, Exception) -> Unit = { what, cause -> Log.e("Nudge", "Could not handle $what", cause) },
) {
    private val mutex = Mutex()

    /** Until then, a missing reminder may just have been swiped away. */
    @Volatile private var clearingUntil: Instant = Instant.EPOCH

    suspend fun sync(): Unit = mutex.withLock {
        val moment = Moment(clock.now(), clock.zone(), settings.current())
        val upcoming = mutableListOf<Wake>()

        // Ascending priority: when several go off together, the most important one is the one that is heard.
        val scheduled = tasks.scheduled().sortedBy { it.priority }
        val names = if (scheduled.isEmpty()) emptyMap() else categories.all().associate { it.id to it.name }
        for (task in scheduled) upcoming += isolated("task ${task.id}", moment) { syncTask(task, moment, names) }
        upcoming += isolated("finished tasks", moment) { (moment.tasksOnScreen.keys - scheduled.map { it.id }.toSet()).forEach(notifier::cancelTask); emptyList() }

        val planner = HabitReminderPlanner(HabitStats(moment.settings.firstDayOfWeek))
        val active = habits.active()
        for (habit in active) upcoming += isolated("habit ${habit.habit.id}", moment) { syncHabit(habit, moment, planner) }
        upcoming += isolated("finished habits", moment) { (moment.habitsOnScreen.keys - active.map { it.habit.id }.toSet()).forEach(notifier::cancelHabit); emptyList() }
        upcoming += isolated("the daily summaries", moment) { listOfNotNull(syncBriefings(moment)) }
        upcoming += isolated("the notification group", moment) { notifier.updateSummary(moment.settings); emptyList() }

        val next = upcoming.minByOrNull { it.at }
        if (next == null) {
            alarms.cancel()
        } else {
            val isUrgent = upcoming.any { it.isUrgent && it.at == next.at }
            alarms.schedule(maxOf(next.at, moment.now.plusSeconds(1)), isUrgent)
        }
        lockedReminders.remember(upcoming.map { it.at }.distinct().sorted())
    }

    /**
     * The user is swiping notifications away. Android reports that one by one and a little late, so for a few seconds
     * nothing is put back. Otherwise "Clear all" would make reminders reappear for a moment.
     */
    fun expectDismissals() {
        clearingUntil = clock.now().plus(CLEARING_TIME)
    }

    /** The user swiped the reminder away. It stays away until its next alert. */
    suspend fun dismissTask(id: Long): Unit = mutex.withLock {
        tasks.updateAlert(id) { it.alert.copy(isDismissed = true) }
        notifier.cancelTask(id)
        notifier.updateSummary(settings.current())
    }

    suspend fun dismissHabit(id: Long): Unit = mutex.withLock {
        habits.updateAlert(id) { it.alert.copy(isDismissed = true) }
        notifier.cancelHabit(id)
        notifier.updateSummary(settings.current())
    }

    private inner class Moment(val now: Instant, val zone: ZoneId, val settings: Settings) {
        /** Asking Android is comparatively slow, so it happens only once. */
        val tasksOnScreen by lazy(LazyThreadSafetyMode.NONE) { notifier.visibleTasks() }
        val habitsOnScreen by lazy(LazyThreadSafetyMode.NONE) { notifier.visibleHabits() }
    }

    private class Wake(val at: Instant, val isUrgent: Boolean = false)

    /** One reminder that fails must not take the others, or the next alarm, down with it. It is tried again soon. */
    private suspend fun isolated(what: String, moment: Moment, block: suspend () -> List<Wake>): List<Wake> = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        report(what, e)
        listOf(Wake(moment.now.plus(RETRY_AFTER)))
    }

    // ---- Tasks --------------------------------------------------------------------------------------------

    private suspend fun syncTask(loaded: Task, moment: Moment, categoryNames: Map<Long, String>): List<Wake> {
        val policy = moment.settings.alertPolicy
        var task = loaded
        if (TaskLifecycle.rollForward(task, policy, moment.now, moment.zone) != null) {
            val rolled = tasks.change(task.id) { TaskLifecycle.rollForward(it, policy, moment.now, moment.zone) }
            if (rolled != null) {
                task = rolled.after
                notifier.cancelTask(task.id)
            }
        }

        var plan = AlertPlanner.plan(task, policy, moment.now, moment.zone)
        var presence: Presence? = null
        if (plan != null && plan.at <= moment.now) {
            val keepsRinging = task.priority == Priority.URGENT && plan.kind != AlertKind.EARLY && moment.settings.ringUntilAnswered
            show(task, plan.kind, moment, categoryNames, isLoud = true, keepsRinging)
            val announced = task
            var isCurrent = false
            val updated = tasks.updateAlert(task.id) {
                isCurrent = it.isActive && it.alert == announced.alert && it.due == announced.due
                if (isCurrent) delivered(it.alert, plan!!, moment.now) else it.alert
            }
            if (updated == null || !isCurrent) {
                // Answered, changed or deleted at this very moment. That counts, not what was planned before.
                notifier.cancelTask(task.id)
                return if (updated == null) emptyList() else syncTask(updated, moment, categoryNames)
            }
            task = updated
            presence = if (keepsRinging) Presence.RINGING else Presence.QUIET
            plan = AlertPlanner.plan(task, policy, moment.now, moment.zone)
        }

        if (presence == null) presence = moment.tasksOnScreen[task.id]
        var lookAgainAt: Instant? = null
        if (presence != null && !task.alert.belongsOnScreen) {
            notifier.cancelTask(task.id)
        } else if (AlertPlanner.isWaiting(task, policy, moment.zone) && !task.alert.isDismissed) {
            lookAgainAt = when (presence) {
                Presence.QUIET, Presence.OUTDATED -> null
                Presence.RINGING -> task.alert.lastAlertAt?.plus(RING_FOR)
                null -> clearingUntil
            }?.takeIf { it > moment.now }
            if (presence != Presence.QUIET && lookAgainAt == null) {
                // Something has cleared it, it still says "today" the day after, or it has been ringing long enough. In that
                // case the noise stops, which takes more than a quiet update, until the next follow-up.
                if (presence == Presence.RINGING) notifier.cancelTask(task.id)
                show(task, AlertKind.REPEAT, moment, categoryNames, isLoud = false)
            }
        }

        val takeover = nextOccurrenceAt(task, moment)
        val next = listOfNotNull(plan?.at, takeover).minOrNull()
        if (next != task.alert.nextAlertAt) tasks.updateAlert(task.id) { it.alert.copy(nextAlertAt = next) }
        return listOfNotNull(next?.let { Wake(it, task.priority == Priority.URGENT) }, lookAgainAt?.let { Wake(it) })
    }

    private suspend fun show(
        task: Task, kind: AlertKind, moment: Moment, categoryNames: Map<Long, String>, isLoud: Boolean, keepsRinging: Boolean = false,
    ) {
        val checklist = tasks.findDetails(task.id)?.subtasks.orEmpty().map { it.title to it.isDone }
        notifier.showTask(TaskAlert(task, kind, categoryNames[task.categoryId], checklist, isLoud, keepsRinging), moment.settings)
    }

    private fun delivered(state: AlertState, plan: PlannedAlert, now: Instant) = state.copy(
        lastAlertAt = now,
        snoozedUntil = null,
        repeatCount = if (plan.kind == AlertKind.REPEAT) state.repeatCount + 1 else 0,
        isDismissed = false,
    )

    private fun nextOccurrenceAt(task: Task, moment: Moment): Instant? {
        val schedule = task.schedule ?: return null
        val slot = task.slot ?: return null
        val due = task.due ?: return null
        val next = ScheduleEngine.nextSlot(schedule, slot) ?: return null
        return AlertPlanner.takesOverAt(next, due, task, moment.settings.alertPolicy, moment.zone)
    }

    // ---- Habits -------------------------------------------------------------------------------------------

    private suspend fun syncHabit(loaded: HabitWithEntries, moment: Moment, planner: HabitReminderPlanner): List<Wake> {
        val id = loaded.habit.id
        var habit = loaded
        var next = planner.plan(habit, moment.now, moment.zone)
        var presence: Presence? = null
        if (next != null && next.at <= moment.now) {
            val day = next.day
            notifier.showHabit(HabitAlert(habit, day), moment.settings)
            var isCurrent = false
            val updated = habits.edit(id) {
                isCurrent = it == loaded.habit
                if (isCurrent) it.copy(remindedFor = day, alert = it.alert.copy(lastAlertAt = moment.now, snoozedUntil = null, isDismissed = false)) else it
            }
            if (updated == null || !isCurrent) {
                // As with tasks: a check-in, snooze or change at this very moment counts.
                notifier.cancelHabit(id)
                return if (updated == null) emptyList() else syncHabit(updated, moment, planner)
            }
            habit = updated
            presence = Presence.QUIET
            next = planner.plan(habit, moment.now, moment.zone)
        }

        if (presence == null) presence = moment.habitsOnScreen[id]
        val waitingFor = planner.waitingFor(habit, moment.now.atZone(moment.zone).toLocalDate())
        var lookAgainAt: Instant? = null
        if (waitingFor == null) {
            if (presence != null) notifier.cancelHabit(id)
        } else if (presence != Presence.QUIET) {
            lookAgainAt = clearingUntil.takeIf { presence == null && it > moment.now }
            if (lookAgainAt == null) notifier.showHabit(HabitAlert(habit, waitingFor, isLoud = false), moment.settings)
        }

        if (next?.at != habit.habit.alert.nextAlertAt) habits.updateAlert(id) { it.alert.copy(nextAlertAt = next?.at) }
        return listOfNotNull(next?.at, lookAgainAt).map { Wake(it) }
    }

    // ---- Morning briefing and evening check-in ------------------------------------------------------------

    private suspend fun syncBriefings(moment: Moment): Wake? {
        val today = moment.now.atZone(moment.zone).toLocalDate()
        val config = moment.settings
        val next = mutableListOf<Instant>()
        for (kind in Briefing.Kind.entries) {
            val isMorning = kind == Briefing.Kind.MORNING
            val isOn = if (isMorning) config.morningBriefing else config.eveningReview
            if (!isOn) continue
            val time = if (isMorning) config.morningBriefingTime else config.eveningReviewTime
            val sentToday = (if (isMorning) config.lastBriefingDate else config.lastReviewDate) == today
            val dueAt = today.atTime(time).atZone(moment.zone).toInstant()
            if (!sentToday && moment.now < dueAt) {
                next += dueAt
                continue
            }
            next += today.plusDays(1).atTime(time).atZone(moment.zone).toInstant()
            if (sentToday) continue
            settings.update { if (isMorning) it.copy(lastBriefingDate = today) else it.copy(lastReviewDate = today) }
            // A morning briefing at noon is noise, not help.
            if (moment.now < dueAt.plus(BriefingWriter.STILL_USEFUL)) {
                briefings.write(kind, tasks, habits, moment.settings)?.let { notifier.showBriefing(it, moment.settings) }
            }
        }
        return next.minOrNull()?.let { Wake(it) }
    }

    companion object {
        /** How soon to try again after something went wrong. */
        val RETRY_AFTER: Duration = Duration.ofMinutes(5)

        /** Long enough to come running from the next room, short enough for a phone left at the office. */
        private val RING_FOR: Duration = Duration.ofMinutes(2)

        /** How long after a swipe others may still be reported. */
        private val CLEARING_TIME: Duration = Duration.ofSeconds(5)
    }
}
