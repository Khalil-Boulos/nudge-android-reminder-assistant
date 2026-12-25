package com.nudge.app.domain.habit

import com.nudge.app.domain.model.HabitSchedule
import com.nudge.app.domain.model.HabitWithEntries
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

enum class StreakUnit { DAYS, TIMES, WEEKS }

data class Streak(val length: Int, val unit: StreakUnit)

data class HabitSummary(
    val current: Streak,
    val best: Streak,
    val totalDaysDone: Int,
    /** Share of expected days done over the last 30 days, or `null` before anything was expected. */
    val last30Days: Float?,
    val thisWeek: PeriodProgress,
)

/** [done] out of [expected] over some period. */
data class PeriodProgress(val done: Int, val expected: Int) {
    val ratio: Float? get() = if (expected == 0) null else (done.toFloat() / expected).coerceIn(0f, 1f)
}

/**
 * Streaks and completion rates. Today never counts against the user: a habit that is still open today is
 * pending, not broken.
 */
class HabitStats(private val weekStart: DayOfWeek = DayOfWeek.MONDAY) {

    fun summary(habit: HabitWithEntries, today: LocalDate) = HabitSummary(
        current = currentStreak(habit, today),
        best = bestStreak(habit, today),
        totalDaysDone = habit.entries.count { it.count >= habit.habit.target },
        last30Days = progress(habit, today.minusDays(29), today, today).ratio,
        thisWeek = progress(habit, weekOf(today), weekOf(today).plusDays(6), today),
    )

    /** Whether the habit asks for something on [date]. */
    fun isExpectedOn(habit: HabitWithEntries, date: LocalDate): Boolean {
        val start = habit.habit.startDate
        if (date < start) return false
        return when (val schedule = habit.habit.schedule) {
            HabitSchedule.Daily -> true
            is HabitSchedule.OnDays -> date.dayOfWeek in schedule.days
            is HabitSchedule.EveryNDays -> ChronoUnit.DAYS.between(start, date) % schedule.interval == 0L
            // Until the week's goal is met every day is a chance to do it.
            is HabitSchedule.TimesPerWeek -> {
                val monday = weekOf(date)
                val doneOnOtherDays = (0L..6L).map(monday::plusDays).count { it != date && it < date && habit.isDoneOn(it) }
                habit.isDoneOn(date) || doneOnOtherDays < schedule.times
            }
        }
    }

    fun currentStreak(habit: HabitWithEntries, today: LocalDate): Streak {
        val schedule = habit.habit.schedule
        if (schedule is HabitSchedule.TimesPerWeek) {
            var week = weekOf(today)
            var length = 0
            if (daysDoneInWeek(habit, week) >= schedule.times) length++
            week = week.minusWeeks(1)
            while (daysDoneInWeek(habit, week) >= schedule.times) {
                length++
                week = week.minusWeeks(1)
            }
            return Streak(length, StreakUnit.WEEKS)
        }
        var length = 0
        var date = today
        val earliest = firstRelevantDay(habit)
        while (date >= earliest) {
            if (isExpectedOn(habit, date) || habit.isDoneBeforeStart(date)) {
                if (habit.isDoneOn(date)) length++ else if (date != today) break
            }
            date = date.minusDays(1)
        }
        return Streak(length, unitOf(schedule))
    }

    fun bestStreak(habit: HabitWithEntries, today: LocalDate): Streak {
        val schedule = habit.habit.schedule
        var best = 0
        var run = 0
        if (schedule is HabitSchedule.TimesPerWeek) {
            var week = weekOf(firstRelevantDay(habit))
            while (week <= today) {
                run = if (daysDoneInWeek(habit, week) >= schedule.times) run + 1 else 0
                best = maxOf(best, run)
                week = week.plusWeeks(1)
            }
            return Streak(best, StreakUnit.WEEKS)
        }
        var date = firstRelevantDay(habit)
        while (date <= today) {
            if (isExpectedOn(habit, date) || habit.isDoneBeforeStart(date)) {
                run = if (habit.isDoneOn(date)) run + 1 else 0
                best = maxOf(best, run)
            }
            date = date.plusDays(1)
        }
        return Streak(best, unitOf(schedule))
    }

    /** Completion between [from] and [to]. Future days and an unfinished today are left out. */
    fun progress(habit: HabitWithEntries, from: LocalDate, to: LocalDate, today: LocalDate): PeriodProgress {
        val first = maxOf(from, firstRelevantDay(habit))
        val last = minOf(to, today)
        if (first > last) return PeriodProgress(0, 0)
        val days = generateSequence(first) { it.plusDays(1) }.takeWhile { it <= last }.toList()
        val schedule = habit.habit.schedule
        if (schedule is HabitSchedule.TimesPerWeek) {
            var done = 0
            var expected = 0
            days.groupBy(::weekOf).values.forEach { week ->
                val target = minOf(schedule.times, week.size)
                done += minOf(target, week.count(habit::isDoneOn))
                expected += target
            }
            return PeriodProgress(done, expected)
        }
        val counted = days.filter { isExpectedOn(habit, it) && (it != today || habit.isDoneOn(it)) }
        return PeriodProgress(counted.count(habit::isDoneOn), counted.size)
    }

    fun monthProgress(habit: HabitWithEntries, month: YearMonth, today: LocalDate): PeriodProgress =
        progress(habit, month.atDay(1), month.atEndOfMonth(), today)

    /** Completion for each of the last [weeks] weeks, oldest first, keyed by the week's first day. */
    fun weeklyTrend(habit: HabitWithEntries, today: LocalDate, weeks: Int): List<Pair<LocalDate, PeriodProgress>> =
        (weeks - 1 downTo 0).map { ago ->
            val start = weekOf(today).minusWeeks(ago.toLong())
            start to progress(habit, start, start.plusDays(6), today)
        }

    fun weekOf(date: LocalDate): LocalDate = date.with(TemporalAdjusters.previousOrSame(weekStart))

    private fun daysDoneInWeek(habit: HabitWithEntries, week: LocalDate): Int =
        (0L..6L).count { habit.isDoneOn(week.plusDays(it)) }

    /** The user may fill in days from before the habit was created; those count too. */
    private fun firstRelevantDay(habit: HabitWithEntries): LocalDate {
        val firstEntry = habit.entries.filter { it.count >= habit.habit.target }.minOfOrNull { it.date }
        return if (firstEntry != null) minOf(firstEntry, habit.habit.startDate) else habit.habit.startDate
    }

    private fun HabitWithEntries.isDoneBeforeStart(date: LocalDate) = date < habit.startDate && isDoneOn(date)

    private fun unitOf(schedule: HabitSchedule) =
        if (schedule == HabitSchedule.Daily) StreakUnit.DAYS else StreakUnit.TIMES
}
