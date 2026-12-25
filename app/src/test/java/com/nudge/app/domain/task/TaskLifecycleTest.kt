package com.nudge.app.domain.task

import com.google.common.truth.Truth.assertThat
import com.nudge.app.domain.model.AlertState
import com.nudge.app.domain.model.Outcome
import com.nudge.app.domain.model.Recurrence
import com.nudge.app.domain.model.Schedule
import com.nudge.app.domain.model.Slot
import com.nudge.app.domain.model.Task
import com.nudge.app.domain.model.TaskStatus
import com.nudge.app.domain.reminder.AlertKind
import com.nudge.app.domain.reminder.AlertPlanner
import com.nudge.app.domain.reminder.AlertPolicy
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

class TaskLifecycleTest {

    private val zone = ZoneId.of("Europe/Berlin")
    private val policy = AlertPolicy()

    private fun at(text: String): Instant = LocalDateTime.parse(text).atZone(zone).toInstant()
    private fun slot(date: String, time: String? = null) = Slot(LocalDate.parse(date), time?.let(LocalTime::parse))

    private fun task(schedule: Schedule?, current: Slot? = null, leads: List<Int> = emptyList(), created: String = "2026-12-01T12:00"): Task {
        val slot = current ?: schedule?.let { TaskLifecycle.initialSlot(it, it.startDate, LocalDateTime.parse(created)) }
        return Task(id = 7, title = "Test", categoryId = 1, schedule = schedule, slot = slot, due = slot, leadMinutes = leads, createdAt = at(created))
    }

    private fun daily(vararg times: String, start: String = "2026-12-01") =
        Schedule(LocalDate.parse(start), times.map(LocalTime::parse), Recurrence.daily())

    private val sundays = Schedule(LocalDate.parse("2026-12-06"), listOf(LocalTime.of(17, 0)), Recurrence.weekly(DayOfWeek.SUNDAY))

    @Test
    fun `completing a one-off closes it`() {
        val change = TaskLifecycle.complete(task(Schedule(LocalDate.parse("2026-12-24"))), at("2026-12-24T10:00"), zone)
        assertThat(change.task.status).isEqualTo(TaskStatus.COMPLETED)
        assertThat(change.task.closedAt).isEqualTo(at("2026-12-24T10:00"))
        assertThat(change.log.single().outcome).isEqualTo(Outcome.COMPLETED)
        assertThat(change.resetChecklist).isFalse()
    }

    @Test
    fun `an undated task can be completed`() {
        val change = TaskLifecycle.complete(task(null), at("2026-12-24T10:00"), zone)
        assertThat(change.task.status).isEqualTo(TaskStatus.COMPLETED)
        assertThat(change.log.single().slot).isNull()
    }

    @Test
    fun `completing a repeating task moves it to the next occurrence`() {
        val change = TaskLifecycle.complete(task(sundays, slot("2026-12-20", "17:00")), at("2026-12-22T09:00"), zone)
        assertThat(change.task.isActive).isTrue()
        assertThat(change.task.due).isEqualTo(slot("2026-12-27", "17:00"))
        assertThat(change.log.single().slot).isEqualTo(slot("2026-12-20", "17:00"))
        assertThat(change.resetChecklist).isTrue()
    }

    @Test
    fun `completing early does not repeat the same occurrence`() {
        val change = TaskLifecycle.complete(task(sundays, slot("2026-12-27", "17:00")), at("2026-12-25T09:00"), zone)
        assertThat(change.task.due).isEqualTo(slot("2027-01-03", "17:00"))
    }

    @Test
    fun `each time of day is its own occurrence`() {
        val medicine = task(daily("08:00", "20:00"), slot("2026-12-24", "08:00"))
        val afterMorning = TaskLifecycle.complete(medicine, at("2026-12-24T08:05"), zone).task
        assertThat(afterMorning.due).isEqualTo(slot("2026-12-24", "20:00"))
        assertThat(TaskLifecycle.complete(afterMorning, at("2026-12-24T20:05"), zone).task.due).isEqualTo(slot("2026-12-25", "08:00"))
    }

    @Test
    fun `the last occurrence of a series closes the task`() {
        val schedule = daily("08:00").copy(recurrence = Recurrence.daily().copy(until = LocalDate.parse("2026-12-24")))
        val change = TaskLifecycle.complete(task(schedule, slot("2026-12-24", "08:00")), at("2026-12-24T08:05"), zone)
        assertThat(change.task.status).isEqualTo(TaskStatus.COMPLETED)
    }

    @Test
    fun `skipping lets a one-off go and advances a series`() {
        assertThat(TaskLifecycle.skip(task(Schedule(LocalDate.parse("2026-12-24"))), at("2026-12-24T10:00"), zone).task.status).isEqualTo(TaskStatus.SKIPPED)
        val series = TaskLifecycle.skip(task(sundays, slot("2026-12-20", "17:00")), at("2026-12-20T18:00"), zone)
        assertThat(series.task.due).isEqualTo(slot("2026-12-27", "17:00"))
        assertThat(series.log.single().outcome).isEqualTo(Outcome.SKIPPED)
    }

    @Test
    fun `postponing a weekly task keeps its weekday`() {
        val postponed = TaskLifecycle.postpone(task(sundays, slot("2026-12-20", "17:00")), slot("2026-12-22", "18:00"), at("2026-12-20T17:05"), zone)
        assertThat(postponed.task.due).isEqualTo(slot("2026-12-22", "18:00"))
        assertThat(postponed.task.postponeCount).isEqualTo(1)
        assertThat(postponed.log.single().outcome).isEqualTo(Outcome.POSTPONED)
        val done = TaskLifecycle.complete(postponed.task, at("2026-12-22T18:10"), zone)
        assertThat(done.task.due).isEqualTo(slot("2026-12-27", "17:00"))
        assertThat(done.task.postponeCount).isEqualTo(0)
    }

    @Test
    fun `postponing a daily task by days absorbs the ones in between`() {
        val postponed = TaskLifecycle.postpone(task(daily("19:00"), slot("2026-12-20", "19:00")), slot("2026-12-23", "19:00"), at("2026-12-20T19:05"), zone).task
        assertThat(TaskLifecycle.rollForward(postponed, policy, at("2026-12-22T20:00"), zone)).isNull()
        assertThat(TaskLifecycle.complete(postponed, at("2026-12-23T19:05"), zone).task.due).isEqualTo(slot("2026-12-24", "19:00"))
    }

    @Test
    fun `postponing a one-off moves the task itself`() {
        val moved = TaskLifecycle.postpone(task(Schedule(LocalDate.parse("2026-12-20"))), slot("2026-12-28", "09:00"), at("2026-12-20T10:00"), zone).task
        assertThat(moved.schedule).isEqualTo(Schedule(LocalDate.parse("2026-12-28"), listOf(LocalTime.of(9, 0))))
        assertThat(moved.due).isEqualTo(slot("2026-12-28", "09:00"))
    }

    @Test
    fun `an ignored occurrence gives way to the next one`() {
        val ignored = task(daily("19:00"), slot("2026-12-20", "19:00"))
        assertThat(TaskLifecycle.rollForward(ignored, policy, at("2026-12-21T18:59"), zone)).isNull()
        val change = TaskLifecycle.rollForward(ignored, policy, at("2026-12-23T20:00"), zone)!!
        assertThat(change.task.due).isEqualTo(slot("2026-12-23", "19:00"))
        assertThat(change.log.map { it.outcome }.toSet()).containsExactly(Outcome.MISSED)
        assertThat(change.log.map { it.slot }).containsExactly(slot("2026-12-20", "19:00"), slot("2026-12-21", "19:00"), slot("2026-12-22", "19:00")).inOrder()
        assertThat(AlertPlanner.plan(change.task, policy, at("2026-12-23T20:00"), zone)!!.kind).isEqualTo(AlertKind.DUE)
    }

    @Test
    fun `an ignored one-off stays overdue for as long as it takes`() {
        assertThat(TaskLifecycle.rollForward(task(Schedule(LocalDate.parse("2026-12-20"))), policy, at("2027-06-01T10:00"), zone)).isNull()
    }

    @Test
    fun `the next occurrence takes over with its heads-up and still delivers it`() {
        val ignored = task(sundays, slot("2026-12-20", "17:00"), leads = listOf(1440))
        val change = TaskLifecycle.rollForward(ignored, policy, at("2026-12-26T17:00"), zone)!!
        assertThat(change.task.due).isEqualTo(slot("2026-12-27", "17:00"))
        val planned = AlertPlanner.plan(change.task, policy, at("2026-12-26T17:00"), zone)!!
        assertThat(planned.kind).isEqualTo(AlertKind.EARLY)
        assertThat(planned.at).isEqualTo(at("2026-12-26T17:00"))
    }

    @Test
    fun `a heads-up as long as the interval does not cut the current occurrence short`() {
        val task = task(daily("19:00"), slot("2026-12-20", "19:00"), leads = listOf(1440))
        assertThat(TaskLifecycle.rollForward(task, policy, at("2026-12-20T19:00"), zone)).isNull()
        assertThat(TaskLifecycle.rollForward(task, policy, at("2026-12-21T19:00"), zone)).isNotNull()
    }

    @Test
    fun `an all-day repeat hands over at midnight and still reminds in the morning`() {
        val vitamins = task(daily(), slot("2026-12-20"))
        val change = TaskLifecycle.rollForward(vitamins, policy, at("2026-12-21T10:30"), zone)!!
        assertThat(change.task.due).isEqualTo(slot("2026-12-21"))
        assertThat(AlertPlanner.plan(change.task, policy, at("2026-12-21T10:30"), zone)!!.at).isEqualTo(at("2026-12-21T09:00"))
    }

    @Test
    fun `months of absence stay bounded`() {
        val hourly = task(daily(*(9..21).map { "%02d:00".format(it) }.toTypedArray(), start = "2026-01-01"), slot("2026-01-01", "09:00"))
        val change = TaskLifecycle.rollForward(hourly, policy, at("2026-12-23T12:30"), zone)!!
        assertThat(change.task.due).isEqualTo(slot("2026-12-23", "12:00"))
        assertThat(change.log).hasSize(100)
    }

    @Test
    fun `editing only the text leaves the reminder alone`() {
        val task = task(sundays, slot("2026-12-20", "17:00")).copy(alert = AlertState(at("2026-12-13T17:01"), lastAlertAt = at("2026-12-20T17:00")))
        assertThat(TaskLifecycle.reschedule(task, sundays.copy(startDate = LocalDate.parse("2026-12-20")), at("2026-12-20T18:00"), zone)).isEqualTo(task)
    }

    @Test
    fun `changing the time keeps the rhythm of the series`() {
        val fortnightly = sundays.copy(recurrence = Recurrence.weekly(DayOfWeek.SUNDAY, interval = 2))
        val task = task(fortnightly, slot("2026-12-20", "17:00"))
        val edited = Schedule(LocalDate.parse("2026-12-20"), listOf(LocalTime.of(20, 0)), fortnightly.recurrence)
        val updated = TaskLifecycle.reschedule(task, edited, at("2026-12-20T18:00"), zone)
        assertThat(updated.schedule!!.startDate).isEqualTo(LocalDate.parse("2026-12-06"))
        assertThat(updated.due).isEqualTo(slot("2026-12-20", "20:00"))
    }

    @Test
    fun `a new schedule starts from the chosen date`() {
        val updated = TaskLifecycle.reschedule(task(null), Schedule(LocalDate.parse("2026-12-30"), listOf(LocalTime.of(9, 0))), at("2026-12-24T10:00"), zone)
        assertThat(updated.due).isEqualTo(slot("2026-12-30", "09:00"))
        assertThat(TaskLifecycle.reschedule(updated, null, at("2026-12-24T10:00"), zone).due).isNull()
    }

    @Test
    fun `times that already passed on the first day are not counted as overdue`() {
        val slot = TaskLifecycle.initialSlot(daily("08:00", "14:00", start = "2026-12-24"), LocalDate.parse("2026-12-24"), LocalDateTime.parse("2026-12-24T10:00"))
        assertThat(slot).isEqualTo(slot("2026-12-24", "14:00"))
        val past = Schedule(LocalDate.parse("2026-12-20"), listOf(LocalTime.of(9, 0)))
        assertThat(TaskLifecycle.initialSlot(past, past.startDate, LocalDateTime.parse("2026-12-24T10:00"))).isEqualTo(slot("2026-12-20", "09:00"))
    }
}
