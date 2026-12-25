package com.nudge.app.domain.reminder

import com.nudge.app.domain.model.Priority
import com.nudge.app.domain.model.Slot
import com.nudge.app.domain.model.Task
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** The user's reminder preferences, reduced to what planning an alert needs. */
data class AlertPolicy(
    val allDayTime: LocalTime = LocalTime.of(9, 0),
    val repeatUntilDone: Boolean = true,
    val repeatMinutes: Map<Priority, Int> = DEFAULT_REPEAT_MINUTES,
    val allDayRepeatMinutes: Int = 180,
    /** Follow-ups per occurrence; `0` keeps going until the task is dealt with. */
    val maxRepeats: Int = 0,
    val quietHours: QuietHours? = QuietHours(LocalTime.of(22, 0), LocalTime.of(7, 0)),
    val urgentIgnoresQuietHours: Boolean = true,
) {
    companion object {
        val DEFAULT_REPEAT_MINUTES = mapOf(
            Priority.LOW to 120,
            Priority.MEDIUM to 30,
            Priority.HIGH to 15,
            Priority.URGENT to 5,
        )
    }
}

/** A nightly window in which follow-ups wait. May cross midnight. */
data class QuietHours(val start: LocalTime, val end: LocalTime) {

    fun contains(time: LocalTime): Boolean = when {
        start == end -> false
        start < end -> time >= start && time < end
        else -> time >= start || time < end
    }

    /** [instant] itself, or the end of the quiet window if it falls inside one. */
    fun defer(instant: Instant, zone: ZoneId): Instant {
        val local = instant.atZone(zone)
        if (!contains(local.toLocalTime())) return instant
        val endDate = if (local.toLocalTime() < end) local.toLocalDate() else local.toLocalDate().plusDays(1)
        return endDate.atTime(end).atZone(zone).toInstant()
    }
}

enum class AlertKind {
    /** A heads-up before the due time. */
    EARLY,
    DUE,

    /** A follow-up because the previous alert was ignored. */
    REPEAT,
    SNOOZE_OVER,
}

data class PlannedAlert(val at: Instant, val kind: AlertKind)

/**
 * Decides when a task should next alert. Pure and deterministic: given the same task state it always
 * returns the same plan, which is why re-running it after a reboot, a clock change or a missed alarm is
 * safe and can never produce a duplicate.
 */
object AlertPlanner {

    private val EVENING: LocalTime = LocalTime.of(18, 0)
    private const val MINUTES_PER_DAY = 24 * 60

    /** The next alert for [task]. If it lies at or before [now], it is due immediately. */
    fun plan(task: Task, policy: AlertPolicy, now: Instant, zone: ZoneId): PlannedAlert? {
        val due = task.due
        if (!task.isActive || due == null) return null
        val state = task.alert

        state.snoozedUntil?.let { return PlannedAlert(it, AlertKind.SNOOZE_OVER) }

        val dueAt = dueAlertAt(due, state.scheduledAt, policy, zone)
        // If the user moved the clock back, a "last alert" in the future must not silence the task.
        val lastAlertAt = state.lastAlertAt?.let { minOf(it, now) }

        if (lastAlertAt == null || lastAlertAt < dueAt) {
            val handledUpTo = maxOf(state.scheduledAt, lastAlertAt ?: Instant.EPOCH)
            val early = task.leadMinutes
                .map { leadAlertAt(it, due, dueAt, policy, zone) }
                .filter { it > handledUpTo && it < dueAt }
                .minOrNull()
            return if (early != null && now < dueAt) PlannedAlert(early, AlertKind.EARLY) else PlannedAlert(dueAt, AlertKind.DUE)
        }

        val interval = repeatInterval(task, policy)
        if (interval <= 0 || (policy.maxRepeats > 0 && state.repeatCount >= policy.maxRepeats)) return null
        val next = maxOf(lastAlertAt.plus(Duration.ofMinutes(interval.toLong())), now)
        val quiet = policy.quietHours?.takeUnless { task.priority == Priority.URGENT && policy.urgentIgnoresQuietHours }
        return PlannedAlert(quiet?.defer(next, zone) ?: next, AlertKind.REPEAT)
    }

    /** Minutes between follow-ups for this task; `0` when it alerts only once. */
    fun repeatInterval(task: Task, policy: AlertPolicy): Int = when {
        task.repeatMinutes != null -> task.repeatMinutes
        !policy.repeatUntilDone -> 0
        task.isAllDay -> policy.allDayRepeatMinutes
        else -> policy.repeatMinutes[task.priority] ?: 0
    }

    /** Alerted, not answered and not snoozed: the reminder is standing in front of the user. */
    fun isWaiting(task: Task, policy: AlertPolicy, zone: ZoneId): Boolean {
        val due = task.due ?: return false
        val alertedAt = task.alert.lastAlertAt ?: return false
        return task.isActive && task.alert.snoozedUntil == null && alertedAt >= dueAlertAt(due, task.alert.scheduledAt, policy, zone)
    }

    /** When the main alert for an occurrence goes off. */
    fun dueAlertAt(due: Slot, scheduledAt: Instant, policy: AlertPolicy, zone: ZoneId): Instant {
        if (due.time != null) return due.date.atTime(due.time).atZone(zone).toInstant()
        val usual = due.date.atTime(policy.allDayTime).atZone(zone).toInstant()
        val scheduled = scheduledAt.atZone(zone)
        val addedTooLateToday = usual <= scheduledAt && scheduled.toLocalDate() == due.date
        return if (addedTooLateToday) laterToday(scheduled.toLocalTime(), due.date, zone) else usual
    }

    /** "Buy milk today", added at 3 PM: the usual morning alert has passed, so pick a useful one. */
    private fun laterToday(added: LocalTime, date: LocalDate, zone: ZoneId): Instant {
        val minutes = added.hour * 60 + added.minute
        val target = when {
            added < EVENING.minusHours(1) -> EVENING.hour * 60
            added.hour < 22 -> minutes + 60
            else -> minutes + 30
        }
        val lastMinute = MINUTES_PER_DAY - 1
        return date.atTime(LocalTime.MIDNIGHT.plusMinutes(target.coerceAtMost(lastMinute).toLong())).atZone(zone).toInstant()
    }

    /** Whole-day leads move by calendar days so "1 day before 9 AM" stays 9 AM across a DST change. */
    private fun leadAlertAt(lead: Int, due: Slot, dueAt: Instant, policy: AlertPolicy, zone: ZoneId): Instant =
        if (lead % MINUTES_PER_DAY == 0) {
            due.date.minusDays((lead / MINUTES_PER_DAY).toLong())
                .atTime(due.time ?: policy.allDayTime).atZone(zone).toInstant()
        } else {
            dueAt.minus(Duration.ofMinutes(lead.toLong()))
        }

    /**
     * When the next occurrence of a repeating task takes over from [current]. That is its start, or its
     * first heads-up if that comes sooner (but never while [current] itself is only just becoming due).
     */
    fun takesOverAt(next: Slot, current: Slot, task: Task, policy: AlertPolicy, zone: ZoneId): Instant {
        val startsAt = next.startsAt.atZone(zone).toInstant()
        val currentDueAt = dueAlertAt(current, Instant.EPOCH, policy, zone)
        val nextDueAt = dueAlertAt(next, Instant.EPOCH, policy, zone)
        val firstHeadsUp = task.leadMinutes
            .map { leadAlertAt(it, next, nextDueAt, policy, zone) }
            .filter { it > currentDueAt }
            .minOrNull()
        return if (firstHeadsUp != null) minOf(firstHeadsUp, startsAt) else startsAt
    }

    /** Whether the occurrence is past due: timed tasks after their time, all-day tasks after their day. */
    fun isOverdue(due: Slot, now: Instant, zone: ZoneId): Boolean =
        if (due.time != null) {
            due.date.atTime(due.time).atZone(zone).toInstant() < now
        } else {
            due.date < now.atZone(zone).toLocalDate()
        }
}
