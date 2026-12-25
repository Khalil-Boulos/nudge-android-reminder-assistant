package com.nudge.app.domain.habit

import com.google.common.truth.Truth.assertThat
import com.nudge.app.domain.model.AlertState
import com.nudge.app.domain.model.CategoryColor
import com.nudge.app.domain.model.Habit
import com.nudge.app.domain.model.HabitEntry
import com.nudge.app.domain.model.HabitSchedule
import com.nudge.app.domain.model.HabitWithEntries
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId

class HabitTest {

    private val zone = ZoneId.of("Europe/Berlin")
    private val stats = HabitStats(DayOfWeek.MONDAY)
    private val planner = HabitReminderPlanner(stats)

    /** A Thursday. */
    private val today = LocalDate.parse("2026-12-24")

    private fun at(text: String): Instant = LocalDateTime.parse(text).atZone(zone).toInstant()

    private fun habit(
        schedule: HabitSchedule,
        vararg done: String,
        start: String = "2026-12-01",
        target: Int = 1,
        reminders: List<LocalTime> = emptyList(),
        alert: AlertState = AlertState(at("2026-12-01T00:00")),
    ) = HabitWithEntries(
        Habit(
            id = 1, name = "Read", icon = "book", color = CategoryColor.TEAL, schedule = schedule, target = target,
            reminderTimes = reminders, startDate = LocalDate.parse(start), createdAt = at("2026-12-01T00:00"), alert = alert,
        ),
        done.map { HabitEntry(1, LocalDate.parse("2026-$it"), target) },
    )

    @Test
    fun `a streak survives until the day is over`() {
        val openToday = habit(HabitSchedule.Daily, "12-21", "12-22", "12-23")
        assertThat(stats.currentStreak(openToday, today)).isEqualTo(Streak(3, StreakUnit.DAYS))
        val doneToday = habit(HabitSchedule.Daily, "12-21", "12-22", "12-23", "12-24")
        assertThat(stats.currentStreak(doneToday, today).length).isEqualTo(4)
        val broken = habit(HabitSchedule.Daily, "12-20", "12-21", "12-22")
        assertThat(stats.currentStreak(broken, today).length).isEqualTo(0)
    }

    @Test
    fun `days off do not break a streak`() {
        val days = HabitSchedule.OnDays(setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY))
        assertThat(stats.currentStreak(habit(days, "12-14", "12-16", "12-21", "12-23"), today)).isEqualTo(Streak(4, StreakUnit.TIMES))
        assertThat(stats.currentStreak(habit(days, "12-14", "12-21", "12-23"), today).length).isEqualTo(2)
        assertThat(stats.currentStreak(habit(HabitSchedule.EveryNDays(3), "12-16", "12-19", "12-22"), today).length).isEqualTo(3)
    }

    @Test
    fun `weekly goals count in weeks`() {
        val habit = habit(HabitSchedule.TimesPerWeek(2), "12-08", "12-10", "12-15", "12-20", "12-22")
        assertThat(stats.currentStreak(habit, today)).isEqualTo(Streak(2, StreakUnit.WEEKS))
        assertThat(stats.currentStreak(habit(HabitSchedule.TimesPerWeek(2), "12-15", "12-20", "12-22", "12-24"), today).length).isEqualTo(2)
        assertThat(stats.bestStreak(habit, today).length).isEqualTo(2)
    }

    @Test
    fun `best streak looks at the whole history`() {
        val habit = habit(HabitSchedule.Daily, "12-02", "12-03", "12-04", "12-05", "12-10", "12-22", "12-23")
        assertThat(stats.bestStreak(habit, today).length).isEqualTo(4)
        assertThat(stats.currentStreak(habit, today).length).isEqualTo(2)
    }

    @Test
    fun `partial days do not count as done`() {
        val water = habit(HabitSchedule.Daily, target = 8).copy(entries = listOf(HabitEntry(1, today, 6)))
        assertThat(water.isDoneOn(today)).isFalse()
        assertThat(water.progressOn(today)).isEqualTo(0.75f)
        assertThat(stats.currentStreak(water, today).length).isEqualTo(0)
    }

    @Test
    fun `completion rates leave out an unfinished today and the future`() {
        val habit = habit(HabitSchedule.Daily, "12-21", "12-22", start = "2026-12-21")
        assertThat(stats.summary(habit, today).thisWeek).isEqualTo(PeriodProgress(2, 3))
        assertThat(stats.monthProgress(habit, YearMonth.of(2026, 12), today)).isEqualTo(PeriodProgress(2, 3))
        assertThat(stats.monthProgress(habit, YearMonth.of(2026, 11), today).ratio).isNull()
        assertThat(stats.weeklyTrend(habit, today, 3).map { it.second.expected }).containsExactly(0, 0, 3).inOrder()
    }

    @Test
    fun `days filled in from before the habit existed count`() {
        val habit = habit(HabitSchedule.Daily, "12-22", "12-23", start = "2026-12-24")
        assertThat(stats.currentStreak(habit, today).length).isEqualTo(2)
    }

    /** When the next reminder comes, and which day it is about if that is another one. */
    private fun next(habit: HabitWithEntries, now: String): String? = planner.plan(habit, at(now), zone)?.let {
        val local = it.at.atZone(zone).toLocalDateTime()
        if (local.toLocalDate() == it.day) "$local" else "$local for ${it.day}"
    }

    @Test
    fun `reminds on scheduled days until done`() {
        val evening = listOf(LocalTime.of(18, 0))
        val since = AlertState(at("2026-12-24T09:00"))
        assertThat(next(habit(HabitSchedule.Daily, reminders = evening, alert = since), "2026-12-24T10:00")).isEqualTo("2026-12-24T18:00")
        assertThat(next(habit(HabitSchedule.Daily, "12-24", reminders = evening, alert = since), "2026-12-24T10:00")).isEqualTo("2026-12-25T18:00")
        val mondays = HabitSchedule.OnDays(setOf(DayOfWeek.MONDAY))
        assertThat(next(habit(mondays, reminders = evening, alert = since), "2026-12-24T10:00")).isEqualTo("2026-12-28T18:00")
        assertThat(next(habit(HabitSchedule.TimesPerWeek(2), "12-21", "12-22", reminders = evening, alert = since), "2026-12-24T10:00")).isEqualTo("2026-12-28T18:00")
        assertThat(next(habit(HabitSchedule.Daily, alert = since), "2026-12-24T10:00")).isNull()
    }

    @Test
    fun `a new habit does not remind about times that already passed`() {
        val habit = habit(HabitSchedule.Daily, start = "2026-12-24", reminders = listOf(LocalTime.of(8, 0)), alert = AlertState(at("2026-12-24T15:00")))
        assertThat(next(habit, "2026-12-24T15:00")).isEqualTo("2026-12-25T08:00")
    }

    @Test
    fun `only the latest missed reminder is delivered`() {
        val habit = habit(HabitSchedule.Daily, reminders = listOf(8, 12, 20).map { LocalTime.of(it, 0) }, alert = AlertState(at("2026-12-01T00:00"), lastAlertAt = at("2026-12-22T20:00")))
        assertThat(next(habit, "2026-12-24T14:00")).isEqualTo("2026-12-24T12:00")
        assertThat(next(habit, "2026-12-24T07:00")).isEqualTo("2026-12-23T20:00")
        val alerted = habit.copy(habit = habit.habit.copy(alert = habit.habit.alert.copy(lastAlertAt = at("2026-12-24T14:00"))))
        assertThat(next(alerted, "2026-12-24T14:00")).isEqualTo("2026-12-24T20:00")
    }

    @Test
    fun `a clock that was ahead does not silence a habit`() {
        val ahead = AlertState(at("2027-06-01T12:00"), lastAlertAt = at("2027-06-01T18:00"))
        assertThat(next(habit(HabitSchedule.Daily, reminders = listOf(LocalTime.of(18, 0)), alert = ahead), "2026-12-24T10:00")).isEqualTo("2026-12-24T18:00")
    }

    @Test
    fun `a snooze lasts until the habit is done, even past midnight`() {
        val reminders = listOf(LocalTime.of(23, 30))
        val alert = AlertState(at("2026-12-01T00:00"), lastAlertAt = at("2026-12-24T23:30"), snoozedUntil = at("2026-12-25T00:15"))
        val open = habit(HabitSchedule.Daily, reminders = reminders, alert = alert).let { it.copy(habit = it.habit.copy(remindedFor = today)) }
        assertThat(next(open, "2026-12-24T23:45")).isEqualTo("2026-12-25T00:15 for 2026-12-24")
        assertThat(next(open, "2026-12-25T00:15")).isEqualTo("2026-12-25T00:15 for 2026-12-24")
        // With the phone off until the evening after, one reminder is enough.
        assertThat(next(open, "2026-12-25T23:40")).isEqualTo("2026-12-25T23:30")
        assertThat(next(open.copy(entries = listOf(HabitEntry(1, today, 1))), "2026-12-24T23:45")).isEqualTo("2026-12-25T23:30")
    }

    @Test
    fun `a reminder waits until its own day is done`() {
        val shown = habit(HabitSchedule.Daily, "12-23", alert = AlertState(at("2026-12-01T00:00"), lastAlertAt = at("2026-12-24T18:00")))
            .let { it.copy(habit = it.habit.copy(remindedFor = today)) }
        assertThat(planner.waitingFor(shown, today)).isEqualTo(today)
        assertThat(planner.waitingFor(shown, today.plusDays(1))).isEqualTo(today)
        assertThat(planner.waitingFor(shown, today.minusDays(1))).isNull()
        assertThat(planner.waitingFor(shown.copy(entries = shown.entries + HabitEntry(1, today, 1)), today)).isNull()
        val dismissed = shown.copy(habit = shown.habit.copy(alert = shown.habit.alert.copy(isDismissed = true)))
        assertThat(planner.waitingFor(dismissed, today)).isNull()
    }
}
