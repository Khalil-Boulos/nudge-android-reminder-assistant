package com.nudge.app.domain.reminder

import com.google.common.truth.Truth.assertThat
import com.nudge.app.domain.model.AlertState
import com.nudge.app.domain.model.Priority
import com.nudge.app.domain.model.Schedule
import com.nudge.app.domain.model.Slot
import com.nudge.app.domain.model.Task
import com.nudge.app.domain.model.TaskStatus
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

class AlertPlannerTest {

    private val berlin = ZoneId.of("Europe/Berlin")
    private val policy = AlertPolicy()

    private fun at(text: String, zone: ZoneId = berlin): Instant = LocalDateTime.parse(text).atZone(zone).toInstant()

    private fun task(
        due: Slot?,
        priority: Priority = Priority.MEDIUM,
        leads: List<Int> = emptyList(),
        repeatMinutes: Int? = null,
        state: AlertState = AlertState(at("2026-12-20T12:00")),
    ) = Task(
        id = 1, title = "Test", categoryId = 1, priority = priority,
        schedule = due?.let { Schedule(it.date, listOfNotNull(it.time)) }, slot = due, due = due,
        leadMinutes = leads, repeatMinutes = repeatMinutes, createdAt = at("2026-12-20T12:00"), alert = state,
    )

    private val evening = Slot(LocalDate.parse("2026-12-24"), LocalTime.of(19, 0))
    private val allDay = Slot(LocalDate.parse("2026-12-24"))

    private fun plan(task: Task, now: String, policy: AlertPolicy = this.policy, zone: ZoneId = berlin) =
        AlertPlanner.plan(task, policy, at(now, zone), zone)

    @Test
    fun `alerts at the due time`() {
        assertThat(plan(task(evening), "2026-12-24T10:00")).isEqualTo(PlannedAlert(at("2026-12-24T19:00"), AlertKind.DUE))
    }

    @Test
    fun `tasks without a date or already closed never alert`() {
        assertThat(plan(task(null), "2026-12-24T10:00")).isNull()
        assertThat(plan(task(evening).copy(status = TaskStatus.COMPLETED), "2026-12-24T10:00")).isNull()
    }

    @Test
    fun `an alert missed while the phone was off is still due`() {
        val planned = plan(task(evening), "2026-12-24T23:30")!!
        assertThat(planned.kind).isEqualTo(AlertKind.DUE)
        assertThat(planned.at).isLessThan(at("2026-12-24T23:30"))
    }

    @Test
    fun `heads-ups come first, each one once`() {
        val task = task(evening, leads = listOf(60, 1440))
        assertThat(plan(task, "2026-12-22T10:00")).isEqualTo(PlannedAlert(at("2026-12-23T19:00"), AlertKind.EARLY))
        val afterFirst = task.copy(alert = task.alert.copy(lastAlertAt = at("2026-12-23T19:00")))
        assertThat(plan(afterFirst, "2026-12-23T19:01")).isEqualTo(PlannedAlert(at("2026-12-24T18:00"), AlertKind.EARLY))
        val afterSecond = task.copy(alert = task.alert.copy(lastAlertAt = at("2026-12-24T18:00")))
        assertThat(plan(afterSecond, "2026-12-24T18:01")).isEqualTo(PlannedAlert(at("2026-12-24T19:00"), AlertKind.DUE))
    }

    @Test
    fun `a heads-up that lies before the task was created is skipped`() {
        val task = task(evening, leads = listOf(1440), state = AlertState(at("2026-12-24T09:00")))
        assertThat(plan(task, "2026-12-24T09:00")).isEqualTo(PlannedAlert(at("2026-12-24T19:00"), AlertKind.DUE))
    }

    @Test
    fun `ignored reminders repeat, faster for higher priority`() {
        fun nextAfterAlert(priority: Priority) =
            plan(task(evening, priority, state = AlertState(at("2026-12-20T12:00"), lastAlertAt = at("2026-12-24T19:00"))), "2026-12-24T19:00")!!
        assertThat(nextAfterAlert(Priority.LOW).at).isEqualTo(at("2026-12-24T21:00"))
        assertThat(nextAfterAlert(Priority.MEDIUM).at).isEqualTo(at("2026-12-24T19:30"))
        assertThat(nextAfterAlert(Priority.HIGH).at).isEqualTo(at("2026-12-24T19:15"))
        assertThat(nextAfterAlert(Priority.URGENT)).isEqualTo(PlannedAlert(at("2026-12-24T19:05"), AlertKind.REPEAT))
    }

    @Test
    fun `a task can override or switch off follow-ups`() {
        val alerted = AlertState(at("2026-12-20T12:00"), lastAlertAt = at("2026-12-24T19:00"))
        assertThat(plan(task(evening, repeatMinutes = 7, state = alerted), "2026-12-24T19:00")!!.at).isEqualTo(at("2026-12-24T19:07"))
        assertThat(plan(task(evening, repeatMinutes = 0, state = alerted), "2026-12-24T19:00")).isNull()
        assertThat(plan(task(evening, state = alerted), "2026-12-24T19:00", policy.copy(repeatUntilDone = false))).isNull()
        assertThat(plan(task(evening, state = alerted.copy(repeatCount = 3)), "2026-12-24T20:30", policy.copy(maxRepeats = 3))).isNull()
    }

    @Test
    fun `follow-ups wait for quiet hours to end, unless urgent`() {
        val alerted = AlertState(at("2026-12-20T12:00"), lastAlertAt = at("2026-12-24T21:45"))
        assertThat(plan(task(evening, state = alerted), "2026-12-24T21:46")!!.at).isEqualTo(at("2026-12-25T07:00"))
        assertThat(plan(task(evening, Priority.URGENT, state = alerted.copy(lastAlertAt = at("2026-12-24T23:00"))), "2026-12-24T23:00")!!.at)
            .isEqualTo(at("2026-12-24T23:05"))
        assertThat(plan(task(evening, Priority.URGENT, state = alerted), "2026-12-24T22:10", policy.copy(urgentIgnoresQuietHours = false))!!.at)
            .isEqualTo(at("2026-12-25T07:00"))
    }

    @Test
    fun `a reminder set for the middle of the night still goes off`() {
        val night = Slot(LocalDate.parse("2026-12-25"), LocalTime.of(2, 0))
        assertThat(plan(task(night), "2026-12-24T20:00")).isEqualTo(PlannedAlert(at("2026-12-25T02:00"), AlertKind.DUE))
    }

    @Test
    fun `snoozing overrides everything until it runs out`() {
        val snoozed = AlertState(at("2026-12-20T12:00"), lastAlertAt = at("2026-12-24T19:00"), snoozedUntil = at("2026-12-24T22:40"))
        assertThat(plan(task(evening, state = snoozed), "2026-12-24T19:01")).isEqualTo(PlannedAlert(at("2026-12-24T22:40"), AlertKind.SNOOZE_OVER))
    }

    @Test
    fun `all-day tasks use the all-day time and a gentler rhythm`() {
        assertThat(plan(task(allDay), "2026-12-23T10:00")).isEqualTo(PlannedAlert(at("2026-12-24T09:00"), AlertKind.DUE))
        val alerted = AlertState(at("2026-12-20T12:00"), lastAlertAt = at("2026-12-24T09:00"))
        assertThat(plan(task(allDay, state = alerted), "2026-12-24T09:01")!!.at).isEqualTo(at("2026-12-24T12:00"))
    }

    @Test
    fun `an all-day task added in the afternoon reminds the same evening`() {
        fun firstAlert(created: String) = plan(task(allDay, state = AlertState(at(created))), created)!!.at
        assertThat(firstAlert("2026-12-24T15:00")).isEqualTo(at("2026-12-24T18:00"))
        assertThat(firstAlert("2026-12-24T19:20")).isEqualTo(at("2026-12-24T20:20"))
        assertThat(firstAlert("2026-12-24T22:15")).isEqualTo(at("2026-12-24T22:45"))
        assertThat(firstAlert("2026-12-24T23:50")).isEqualTo(at("2026-12-24T23:59"))
        assertThat(firstAlert("2026-12-24T07:00")).isEqualTo(at("2026-12-24T09:00"))
    }

    @Test
    fun `seven in the evening stays seven when the time zone changes`() {
        val tokyo = ZoneId.of("Asia/Tokyo")
        val planned = plan(task(evening), "2026-12-24T10:00", zone = tokyo)!!
        assertThat(planned.at.atZone(tokyo).toLocalTime()).isEqualTo(LocalTime.of(19, 0))
        assertThat(planned.at).isNotEqualTo(at("2026-12-24T19:00", berlin))
    }

    @Test
    fun `daylight saving changes do not move or lose a reminder`() {
        // Berlin skips 02:00-03:00 on 28 March 2027 and repeats it on 31 October 2027.
        val skipped = Slot(LocalDate.parse("2027-03-28"), LocalTime.of(2, 30))
        assertThat(plan(task(skipped), "2027-03-27T12:00")!!.at.atZone(berlin).toLocalTime()).isEqualTo(LocalTime.of(3, 30))
        val repeated = Slot(LocalDate.parse("2027-10-31"), LocalTime.of(2, 30))
        assertThat(plan(task(repeated), "2027-10-30T12:00")!!.at).isEqualTo(Instant.parse("2027-10-31T00:30:00Z"))
        // "One day before 9:00" is 9:00 the day before, even though that day has only 23 hours.
        val morning = Slot(LocalDate.parse("2027-03-28"), LocalTime.of(9, 0))
        val lead = plan(task(morning, leads = listOf(1440)), "2027-03-26T12:00")!!.at
        assertThat(lead.atZone(berlin).toLocalDateTime()).isEqualTo(LocalDateTime.parse("2027-03-27T09:00"))
    }

    @Test
    fun `setting the clock back does not silence a reminder`() {
        val alerted = AlertState(at("2026-12-20T12:00"), lastAlertAt = at("2026-12-26T12:00"))
        val planned = plan(task(evening, state = alerted), "2026-12-24T19:10")!!
        assertThat(planned.at).isEqualTo(at("2026-12-24T19:40"))
    }

    @Test
    fun `quiet hours can cross midnight or not`() {
        val night = QuietHours(LocalTime.of(22, 0), LocalTime.of(7, 0))
        assertThat(night.contains(LocalTime.of(23, 0))).isTrue()
        assertThat(night.contains(LocalTime.of(6, 59))).isTrue()
        assertThat(night.contains(LocalTime.of(7, 0))).isFalse()
        assertThat(night.defer(at("2026-12-25T03:00"), berlin)).isEqualTo(at("2026-12-25T07:00"))
        val siesta = QuietHours(LocalTime.of(13, 0), LocalTime.of(15, 0))
        assertThat(siesta.defer(at("2026-12-25T13:30"), berlin)).isEqualTo(at("2026-12-25T15:00"))
        assertThat(QuietHours(LocalTime.NOON, LocalTime.NOON).contains(LocalTime.NOON)).isFalse()
    }
}
