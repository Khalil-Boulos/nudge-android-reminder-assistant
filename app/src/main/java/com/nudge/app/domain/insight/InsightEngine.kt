package com.nudge.app.domain.insight

import com.nudge.app.domain.habit.HabitStats
import com.nudge.app.domain.habit.StreakUnit
import com.nudge.app.domain.model.Habit
import com.nudge.app.domain.model.HabitWithEntries
import com.nudge.app.domain.model.LoggedTask
import com.nudge.app.domain.model.Outcome
import com.nudge.app.domain.model.Task
import com.nudge.app.domain.reminder.AlertPlanner
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** A single, actionable observation. [key] identifies it so a dismissed one stays dismissed. */
sealed interface Insight {
    val key: String

    data class OverduePileUp(val count: Int, val date: LocalDate) : Insight {
        override val key get() = "overdue/$date"
    }

    data class OftenPostponed(val task: Task) : Insight {
        override val key get() = "postponed/${task.id}/${task.postponeCount}"
    }

    /** The user reliably finishes this at another time than Nudge reminds them. */
    data class BetterTime(val task: Task, val suggested: LocalTime) : Insight {
        override val key get() = "time/${task.id}/$suggested"
    }

    data class StreakAtRisk(val habit: Habit, val days: Int, val date: LocalDate) : Insight {
        override val key get() = "streak/${habit.id}/$date"
    }

    data class BusyDayAhead(val date: LocalDate, val count: Int) : Insight {
        override val key get() = "busy/$date"
    }
}

/**
 * Looks at the user's own data for the one thing most worth mentioning right now. Runs entirely on the
 * device and only speaks up when there is something to act on.
 */
class InsightEngine(private val stats: HabitStats) {

    data class Input(
        val active: List<Task>,
        val history: List<LoggedTask>,
        val habits: List<HabitWithEntries>,
        val tomorrowCount: Int,
        val dismissed: Set<String>,
        val now: Instant,
        val zone: ZoneId,
    )

    fun pick(input: Input): Insight? = candidates(input).firstOrNull { it.key !in input.dismissed }

    private fun candidates(input: Input): Sequence<Insight> = sequence {
        val local = input.now.atZone(input.zone)
        val today = local.toLocalDate()

        val overdue = input.active.count { it.due != null && AlertPlanner.isOverdue(it.due, input.now, input.zone) }
        if (overdue >= PILE_UP) yield(Insight.OverduePileUp(overdue, today))

        input.active.filter { it.postponeCount >= OFTEN }.maxByOrNull { it.postponeCount }
            ?.let { yield(Insight.OftenPostponed(it)) }

        if (local.toLocalTime() >= EVENING) {
            input.habits.asSequence()
                .filter { !it.habit.isArchived && !it.isDoneOn(today) && stats.isExpectedOn(it, today) }
                .map { it.habit to stats.currentStreak(it, today) }
                .filter { (_, streak) -> streak.unit != StreakUnit.WEEKS && streak.length >= STREAK_WORTH_SAVING }
                .maxByOrNull { (_, streak) -> streak.length }
                ?.let { (habit, streak) -> yield(Insight.StreakAtRisk(habit, streak.length, today)) }
        }

        input.active.forEach { task ->
            betterTime(task, input.history, today, input.zone)?.let { yield(Insight.BetterTime(task, it)) }
        }

        if (input.tomorrowCount >= BUSY_DAY && local.toLocalTime() >= AFTERNOON) {
            yield(Insight.BusyDayAhead(today.plusDays(1), input.tomorrowCount))
        }
    }

    /** The typical completion time, if it is consistently well after the reminder. */
    fun betterTime(task: Task, history: List<LoggedTask>, today: LocalDate, zone: ZoneId): LocalTime? {
        val time = task.schedule?.takeIf { it.recurrence != null }?.times?.singleOrNull() ?: return null
        val delays = history.asSequence()
            .map { it.entry }
            .filter { it.taskId == task.id && it.outcome == Outcome.COMPLETED && it.slot?.time == time }
            .filter { it.slot!!.date == it.localDate && ChronoUnit.DAYS.between(it.localDate, today) <= HISTORY_DAYS }
            .map { ChronoUnit.MINUTES.between(time, it.at.atZone(zone).toLocalTime()) }
            .sorted().toList()
        if (delays.size < MIN_SAMPLES) return null
        val median = delays[delays.size / 2]
        val spread = delays[delays.size * 3 / 4] - delays[delays.size / 4]
        if (median < MIN_DELAY || spread > MAX_SPREAD) return null
        val rounded = (median + ROUND_TO / 2) / ROUND_TO * ROUND_TO
        val suggested = time.toSecondOfDay() / 60 + rounded
        return if (suggested < 24 * 60) LocalTime.of((suggested / 60).toInt(), (suggested % 60).toInt()) else null
    }

    private companion object {
        const val PILE_UP = 3
        const val OFTEN = 3
        const val STREAK_WORTH_SAVING = 3
        const val BUSY_DAY = 6
        const val MIN_SAMPLES = 5
        const val MIN_DELAY = 45
        const val MAX_SPREAD = 60
        const val ROUND_TO = 15
        const val HISTORY_DAYS = 45
        val EVENING: LocalTime = LocalTime.of(18, 0)
        val AFTERNOON: LocalTime = LocalTime.of(15, 0)
    }
}
