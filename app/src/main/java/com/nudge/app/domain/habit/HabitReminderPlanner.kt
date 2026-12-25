package com.nudge.app.domain.habit

import com.nudge.app.domain.model.HabitWithEntries
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** @param day What the reminder is about. By the time it goes off, or is answered, that day may be over. */
data class HabitReminder(val at: Instant, val day: LocalDate)

/** Decides when a habit should next remind the user. Mirrors the task planner, minus the follow-ups. */
class HabitReminderPlanner(private val stats: HabitStats) {

    fun plan(habit: HabitWithEntries, now: Instant, zone: ZoneId): HabitReminder? {
        val model = habit.habit
        if (model.isArchived) return null
        val regular = nextRegular(habit, now, zone)
        val snoozedUntil = model.alert.snoozedUntil ?: return regular
        val snoozed = HabitReminder(snoozedUntil, model.remindedFor ?: now.atZone(zone).toLocalDate())
        // Nothing cuts a snooze short. If the phone was off until another reminder had passed as well, that one is enough.
        val isSuperseded = snoozed.at <= now && regular != null && regular.at <= now
        return if (isSuperseded || !isOpen(habit, snoozed.day)) regular else snoozed
    }

    /** The day of a reminder that has been shown and still waits for an answer, or null if there is none. */
    fun waitingFor(habit: HabitWithEntries, today: LocalDate): LocalDate? {
        val day = habit.habit.remindedFor ?: return null
        val isWaiting = !habit.habit.isArchived && habit.habit.alert.belongsOnScreen && isOpen(habit, day)
        // After a flight to the west, or a correction of the clock, that day may not have begun yet.
        return day.takeIf { isWaiting && day <= today }
    }

    private fun nextRegular(habit: HabitWithEntries, now: Instant, zone: ZoneId): HabitReminder? {
        val times = habit.habit.reminderTimes.sorted()
        if (times.isEmpty()) return null
        val alert = habit.habit.alert
        val handledUpTo = minOf(maxOf(alert.scheduledAt, alert.lastAlertAt ?: Instant.EPOCH), now)
        // Several may have been missed while the phone was off; only the latest is still useful.
        var missed: HabitReminder? = null
        // The last reminder of a day may be delivered after midnight, so this starts with yesterday.
        val yesterday = now.atZone(zone).toLocalDate().minusDays(1)
        for (offset in 0..MAX_LOOKAHEAD_DAYS) {
            val day = yesterday.plusDays(offset)
            if (!isOpen(habit, day)) continue
            for (time in times) {
                val reminder = HabitReminder(day.atTime(time).atZone(zone).toInstant(), day)
                if (reminder.at > now) return missed ?: reminder
                if (reminder.at > handledUpTo) missed = reminder
            }
        }
        return missed
    }

    private fun isOpen(habit: HabitWithEntries, day: LocalDate) = !habit.isDoneOn(day) && stats.isExpectedOn(habit, day)

    private companion object {
        /** Longer than any schedule the editor offers (every 30 days). */
        const val MAX_LOOKAHEAD_DAYS = 62L
    }
}
