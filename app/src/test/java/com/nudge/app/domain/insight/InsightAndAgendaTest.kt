package com.nudge.app.domain.insight

import com.google.common.truth.Truth.assertThat
import com.nudge.app.domain.format.Formats
import com.nudge.app.domain.habit.HabitStats
import com.nudge.app.domain.model.LogEntry
import com.nudge.app.domain.model.LoggedTask
import com.nudge.app.domain.model.MonthlyMode
import com.nudge.app.domain.model.Outcome
import com.nudge.app.domain.model.Recurrence
import com.nudge.app.domain.model.Schedule
import com.nudge.app.domain.model.Slot
import com.nudge.app.domain.model.Task
import com.nudge.app.domain.model.TaskWithSubtasks
import com.nudge.app.domain.task.Agenda
import com.nudge.app.domain.task.AgendaState
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

class InsightAndAgendaTest {

    private val zone = ZoneId.of("Europe/Berlin")
    private val today = LocalDate.parse("2026-12-24")
    private val engine = InsightEngine(HabitStats())

    private fun at(text: String): Instant = LocalDateTime.parse(text).atZone(zone).toInstant()

    private fun daily(id: Long, time: String, current: String = "2026-12-24") = Task(
        id = id, title = "Task $id", categoryId = 1, createdAt = at("2026-11-01T00:00"),
        schedule = Schedule(LocalDate.parse("2026-11-01"), listOf(LocalTime.parse(time)), Recurrence.daily()),
        slot = Slot(LocalDate.parse(current), LocalTime.parse(time)), due = Slot(LocalDate.parse(current), LocalTime.parse(time)),
    )

    private fun done(task: Task, date: String, time: String): LoggedTask {
        val day = LocalDate.parse(date)
        return LoggedTask(LogEntry(1, task.id, Slot(day, task.schedule!!.times.single()), Outcome.COMPLETED, at("${date}T$time"), day), task)
    }

    private fun input(active: List<Task>, history: List<LoggedTask> = emptyList(), dismissed: Set<String> = emptySet(), tomorrow: Int = 0) =
        InsightEngine.Input(active, history, emptyList(), tomorrow, dismissed, at("2026-12-24T16:00"), zone)

    @Test
    fun `suggests a better time once the pattern is clear`() {
        val study = daily(1, "19:00")
        val late = listOf("20:55", "21:05", "21:00", "21:10", "20:50").mapIndexed { i, time -> done(study, "2026-12-${15 + i}", time) }
        assertThat(engine.pick(input(listOf(study), late))).isEqualTo(Insight.BetterTime(study, LocalTime.of(21, 0)))
        assertThat(engine.pick(input(listOf(study), late.take(4)))).isNull()
        val erratic = listOf("19:05", "23:00", "20:00", "22:00", "19:10").mapIndexed { i, time -> done(study, "2026-12-${15 + i}", time) }
        assertThat(engine.pick(input(listOf(study), erratic))).isNull()
        val prompt = List(6) { done(study, "2026-12-${15 + it}", "19:10") }
        assertThat(engine.pick(input(listOf(study), prompt))).isNull()
    }

    @Test
    fun `mentions the most pressing thing and respects dismissals`() {
        val overdue = List(3) { daily(it + 1L, "08:00") }
        val stuck = daily(9, "23:00").copy(postponeCount = 4)
        assertThat(engine.pick(input(overdue + stuck))).isEqualTo(Insight.OverduePileUp(3, today))
        assertThat(engine.pick(input(overdue + stuck, dismissed = setOf("overdue/2026-12-24")))).isEqualTo(Insight.OftenPostponed(stuck))
        assertThat(engine.pick(input(emptyList(), tomorrow = 7))).isEqualTo(Insight.BusyDayAhead(today.plusDays(1), 7))
        assertThat(engine.pick(input(emptyList()))).isNull()
    }

    @Test
    fun `a day shows open, later and finished occurrences`() {
        val water = Task(
            id = 1, title = "Water", categoryId = 1, createdAt = at("2026-12-01T00:00"),
            schedule = Schedule(LocalDate.parse("2026-12-01"), listOf(9, 13, 17, 21).map { LocalTime.of(it, 0) }, Recurrence.daily()),
            slot = Slot(today, LocalTime.of(13, 0)), due = Slot(today, LocalTime.of(13, 0)),
        )
        val history = listOf(LoggedTask(LogEntry(5, 1, Slot(today, LocalTime.of(9, 0)), Outcome.COMPLETED, at("2026-12-24T09:10"), today), water))
        val agenda = Agenda.build(listOf(TaskWithSubtasks(water, emptyList())), history, today, today.plusDays(2), at("2026-12-24T14:00"), zone)
        assertThat(agenda.getValue(today).map { it.slot.time!!.hour to it.state }).containsExactly(
            9 to AgendaState.DONE, 13 to AgendaState.OPEN, 17 to AgendaState.PLANNED, 21 to AgendaState.PLANNED,
        ).inOrder()
        assertThat(agenda.getValue(today)[1].isOverdue).isTrue()
        assertThat(agenda.getValue(today.plusDays(1))).hasSize(4)
        assertThat(agenda.values.flatten().map { it.key }).containsNoDuplicates()
    }

    @Test
    fun `far away months are found without walking every day`() {
        val agenda = Agenda.build(listOf(TaskWithSubtasks(daily(1, "19:00"), emptyList())), emptyList(), LocalDate.parse("2036-01-01"), LocalDate.parse("2036-01-31"), at("2026-12-24T14:00"), zone)
        assertThat(agenda).hasSize(31)
    }

    @Test
    fun `schedules read naturally`() {
        val formats = Formats()
        fun text(rule: Recurrence) = formats.repeat(rule, today)
        assertThat(text(Recurrence.daily())).isEqualTo("Every day")
        assertThat(text(Recurrence.daily(3))).isEqualTo("Every 3 days")
        assertThat(text(Recurrence.weekly(*Recurrence.WEEKDAYS.toTypedArray()))).isEqualTo("Every weekday")
        assertThat(text(Recurrence.weekly(DayOfWeek.WEDNESDAY, DayOfWeek.MONDAY, DayOfWeek.FRIDAY))).isEqualTo("Every Mon, Wed & Fri")
        assertThat(text(Recurrence.weekly(DayOfWeek.TUESDAY, interval = 2))).isEqualTo("Every 2 weeks on Tuesday")
        assertThat(text(Recurrence.monthly())).isEqualTo("Monthly on the 24th")
        assertThat(text(Recurrence.monthly(mode = MonthlyMode.WEEKDAY_OF_MONTH))).isEqualTo("Monthly on the 4th Thu")
        assertThat(text(Recurrence.yearly())).isEqualTo("Every year on 24 Dec")
        assertThat(text(Recurrence.daily().copy(until = today.plusDays(2)))).isEqualTo("Every day until 26 Dec")
        assertThat(formats.slot(Slot(today.plusDays(1), LocalTime.of(19, 0)), today)).isEqualTo("Tomorrow, 7:00 PM")
        assertThat(Formats(is24Hour = true, dayFirst = false).slot(Slot(today.plusDays(2), LocalTime.of(7, 5)), today)).isEqualTo("Sat, Dec 26, 07:05")
        assertThat(formats.duration(90)).isEqualTo("1 h 30 min")
        assertThat(formats.lead(1440)).isEqualTo("1 day before")
        assertThat(formats.countdown(today.plusDays(21), today)).isEqualTo("in 3 weeks")
        assertThat(listOf(1, 2, 3, 11, 12, 13, 21, 22).map(Formats::ordinal)).containsExactly("1st", "2nd", "3rd", "11th", "12th", "13th", "21st", "22nd").inOrder()
    }
}
