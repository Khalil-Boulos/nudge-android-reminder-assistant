package com.nudge.app.reminders

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.nudge.app.domain.AppClock
import com.nudge.app.domain.model.CategoryColor
import com.nudge.app.domain.model.Habit
import com.nudge.app.domain.model.LoggedTask
import com.nudge.app.domain.model.Outcome
import com.nudge.app.domain.model.Priority
import com.nudge.app.domain.model.Recurrence
import com.nudge.app.domain.model.Slot
import com.nudge.app.domain.model.Task
import com.nudge.app.domain.model.TaskStatus
import com.nudge.app.domain.reminder.AlertKind.DUE
import com.nudge.app.domain.reminder.AlertKind.EARLY
import com.nudge.app.domain.reminder.AlertKind.REPEAT
import com.nudge.app.domain.reminder.AlertKind.SNOOZE_OVER
import com.nudge.app.domain.settings.Settings
import com.nudge.app.domain.task.TaskDraft
import com.nudge.app.domain.task.TaskLifecycle
import com.nudge.app.testing.ReminderHarness
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReminderEngineTest {

    @Test fun `a reminder goes off on time and exactly once`() = runBlocking<Unit> {
        val h = ReminderHarness("2026-12-24T18:00")
        h.remind("Study", at = "2026-12-24T19:00")
        assertThat(h.notifier.alerts).isEmpty()
        assertThat(h.nextAlarm).isEqualTo("2026-12-24T19:00")

        h.ring()
        repeat(5) { h.engine.sync() }

        assertThat(h.notifier.kinds).containsExactly(DUE)
        assertThat(h.nextAlarm).isEqualTo("2026-12-24T19:30")
    }

    @Test fun `ignoring a reminder brings it back until it is done`() = runBlocking<Unit> {
        val h = ReminderHarness("2026-12-24T09:00")
        val id = h.remind("Pay rent", at = "2026-12-24T10:00", priority = Priority.HIGH)
        repeat(4) { h.ring() }
        assertThat(h.notifier.kinds).containsExactly(DUE, REPEAT, REPEAT, REPEAT).inOrder()
        assertThat(h.clock.local().toLocalTime()).isEqualTo(LocalTime.of(10, 45))

        h.taskActions.complete(id)

        assertThat(h.notifier.visible).isEmpty()
        assertThat(h.nextAlarm).isNull()
        assertThat(h.tasks.find(id)!!.status).isEqualTo(TaskStatus.COMPLETED)
    }

    @Test fun `a reminder that cannot be shown does not hold up the others and is tried again`() = runBlocking<Unit> {
        val h = ReminderHarness("2026-12-24T09:00")
        val broken = h.remind("Broken", at = "2026-12-24T10:00")
        val fine = h.remind("Fine", at = "2026-12-24T10:00", priority = Priority.HIGH)
        h.notifier.brokenTask = broken
        h.ring()
        assertThat(h.notifier.visible).containsExactly(fine)
        assertThat(h.problems).containsExactly("task $broken")
        assertThat(h.nextAlarm).isEqualTo("2026-12-24T10:05")

        h.notifier.brokenTask = null
        h.ring()
        assertThat(h.notifier.visible).containsExactly(fine, broken)
        assertThat(h.nextAlarm).isEqualTo("2026-12-24T10:15")
    }

    @Test fun `follow-ups respect the night, but resume in the morning`() = runBlocking<Unit> {
        val h = ReminderHarness("2026-12-24T21:00")
        h.remind("Lock the shed", at = "2026-12-24T21:45")
        h.ring()
        assertThat(h.nextAlarm).isEqualTo("2026-12-25T07:00")
        h.ring()
        assertThat(h.notifier.kinds).containsExactly(DUE, REPEAT).inOrder()
        assertThat(h.nextAlarm).isEqualTo("2026-12-25T07:30")
    }

    @Test fun `urgent reminders ring at night and use the alarm-clock lane`() = runBlocking<Unit> {
        val h = ReminderHarness("2026-12-24T23:00")
        h.remind("Insulin", at = "2026-12-25T02:00", priority = Priority.URGENT)
        assertThat(h.alarms.isUrgent).isTrue()
        h.ring()
        h.ring()
        assertThat(h.nextAlarm).isEqualTo("2026-12-25T02:05")
        assertThat(h.alarms.isUrgent).isTrue()
    }

    @Test fun `an urgent reminder nobody hears pauses after two minutes and rings again with its follow-up`() = runBlocking<Unit> {
        val h = ReminderHarness("2026-12-24T12:00")
        val id = h.remind("Insulin", at = "2026-12-24T13:00", priority = Priority.URGENT)
        h.ring()
        assertThat(h.notifier.ringing).containsExactly(id)
        assertThat(h.nextAlarm).isEqualTo("2026-12-24T13:02")

        h.killProcess()
        h.ring()
        assertThat(h.notifier.ringing).isEmpty()
        assertThat(h.notifier.visible).containsExactly(id)
        assertThat(h.nextAlarm).isEqualTo("2026-12-24T13:05")

        h.ring()
        assertThat(h.notifier.ringing).containsExactly(id)
        assertThat(h.notifier.alerts.map { it.isLoud }).containsExactly(true, false, true).inOrder()
        assertThat(h.nextAlarm).isEqualTo("2026-12-24T13:07")
        // The pause is not an answer, so it does not count as a follow-up either.
        assertThat(h.tasks.find(id)!!.alert.repeatCount).isEqualTo(1)

        h.taskActions.complete(id)
        assertThat(h.nextAlarm).isNull()
    }

    @Test fun `snoozing hides the reminder and brings it back`() = runBlocking<Unit> {
        val h = ReminderHarness("2026-12-24T18:00")
        val id = h.remind("Call the bank", at = "2026-12-24T18:30")
        h.ring()
        h.taskActions.snooze(id, 15)
        assertThat(h.notifier.visible).isEmpty()
        assertThat(h.nextAlarm).isEqualTo("2026-12-24T18:45")
        h.engine.sync()
        assertThat(h.notifier.alerts).hasSize(1)

        h.ring()
        assertThat(h.notifier.kinds).containsExactly(DUE, SNOOZE_OVER).inOrder()
        assertThat(h.nextAlarm).isEqualTo("2026-12-24T19:15")
    }

    @Test fun `a phone that was off catches up with one alert, not one per missed follow-up`() = runBlocking<Unit> {
        val h = ReminderHarness("2026-12-24T18:00")
        h.remind("Take the bins out", at = "2026-12-24T19:00")
        h.clock.set("2026-12-25T09:12")
        h.killProcess()
        h.engine.sync()
        assertThat(h.notifier.kinds).containsExactly(DUE)
        assertThat(h.nextAlarm).isEqualTo("2026-12-25T09:42")
    }

    @Test fun `a restart puts waiting reminders back without making a sound`() = runBlocking<Unit> {
        val h = ReminderHarness("2026-12-24T18:00")
        val id = h.remind("Water the plants", at = "2026-12-24T18:30")
        h.remind("Later", at = "2026-12-24T22:00")
        h.ring()
        // Restart: Android has dropped every notification and every alarm.
        h.notifier.cancelAll()
        h.alarms.cancel()
        h.killProcess()
        h.clock.advance(Duration.ofMinutes(5))

        h.engine.sync()

        assertThat(h.notifier.visible).containsExactly(id)
        assertThat(h.notifier.alerts.last().isLoud).isFalse()
        assertThat(h.nextAlarm).isEqualTo("2026-12-24T19:00")
        // A second pass finds it in place and leaves it alone.
        h.engine.sync()
        assertThat(h.notifier.alerts).hasSize(2)
    }

    @Test fun `a reminder that got lost comes back quietly, whatever the reason`() = runBlocking<Unit> {
        val h = ReminderHarness("2026-12-24T18:00")
        val id = h.remind("Pay the rent", at = "2026-12-24T18:30", repeatMinutes = 0)
        h.ring()
        assertThat(h.nextAlarm).isNull()
        h.notifier.visible.clear()
        h.clock.advance(Duration.ofMinutes(50))
        h.engine.sync()
        assertThat(h.notifier.visible).containsExactly(id)
        assertThat(h.notifier.alerts.map { it.isLoud }).containsExactly(true, false).inOrder()
    }

    @Test fun `a reminder left over from yesterday quietly stops saying today`() = runBlocking<Unit> {
        val h = ReminderHarness("2026-12-24T18:00")
        val id = h.remind("Pay the rent", at = "2026-12-24T18:30", repeatMinutes = 0)
        h.ring()
        h.clock.set("2026-12-24T23:50")
        h.engine.sync()
        assertThat(h.notifier.alerts).hasSize(1)
        h.clock.set("2026-12-25T00:40")
        repeat(2) { h.engine.sync() }
        assertThat(h.notifier.alerts.map { it.isLoud }).containsExactly(true, false).inOrder()
        assertThat(h.notifier.visible).containsExactly(id)
    }

    @Test fun `a reminder that was swiped away stays away until its next follow-up`() = runBlocking<Unit> {
        val h = ReminderHarness("2026-12-24T18:00")
        val id = h.remind("Call the bank", at = "2026-12-24T18:30")
        h.ring()
        h.engine.dismissTask(id)
        h.killProcess()
        repeat(2) { h.engine.sync() }
        assertThat(h.notifier.visible).isEmpty()
        assertThat(h.nextAlarm).isEqualTo("2026-12-24T19:00")

        h.ring()
        assertThat(h.notifier.visible).containsExactly(id)
        assertThat(h.notifier.kinds).containsExactly(DUE, REPEAT).inOrder()
        // From here on it counts as waiting again, so it does not get lost either.
        h.notifier.visible.clear()
        h.engine.sync()
        assertThat(h.notifier.visible).containsExactly(id)
    }

    @Test fun `while the user is clearing notifications, none of them flickers back`() = runBlocking<Unit> {
        val h = ReminderHarness("2026-12-24T18:00")
        val first = h.remind("First", at = "2026-12-24T18:30")
        val second = h.remind("Second", at = "2026-12-24T18:30")
        val lost = h.remind("Third", at = "2026-12-24T18:30")
        h.ring()
        val before = h.notifier.alerts.size
        // "Clear all": everything is gone at once, but the app hears of it one by one.
        h.notifier.visible.clear()
        h.engine.expectDismissals()
        h.engine.sync()
        h.engine.dismissTask(first)
        h.engine.sync()
        h.engine.dismissTask(second)
        assertThat(h.notifier.alerts).hasSize(before)
        // The one nobody has swiped away returns a few seconds later.
        assertThat(h.alarms.next).isEqualTo(h.clock.now().plusSeconds(5))
        h.ring()
        assertThat(h.notifier.visible).containsExactly(lost)
        assertThat(h.nextAlarm).isEqualTo("2026-12-24T19:00")
    }

    @Test fun `a notification that outlived the answer is removed`() = runBlocking<Unit> {
        val h = ReminderHarness("2026-12-24T18:00")
        val done = h.remind("Done", at = "2026-12-24T18:30")
        val snoozed = h.remind("Snoozed", at = "2026-12-24T18:30")
        val postponed = h.remind("Postponed", at = "2026-12-24T18:30")
        val deleted = h.remind("Deleted", at = "2026-12-24T18:30")
        val open = h.remind("Open", at = "2026-12-24T18:30")
        val soon = h.remind("Soon", at = "2026-12-24T19:00", leadMinutes = listOf(30))
        h.ring()
        val shown = setOf(done, snoozed, postponed, deleted, open, soon)
        assertThat(h.notifier.visible).isEqualTo(shown)
        h.taskActions.complete(done)
        h.taskActions.snooze(snoozed, 30)
        h.taskActions.postpone(postponed, Slot(LocalDate.parse("2026-12-26")))
        h.taskActions.delete(deleted)
        // Another sync was just putting reminders back and had not heard of the answers yet.
        h.notifier.visible += shown
        h.engine.sync()
        assertThat(h.notifier.visible).containsExactly(open, soon)
        assertThat(h.nextAlarm).isEqualTo("2026-12-24T19:00")
    }

    @Test fun `an answer counts even if it comes the very moment the reminder appears`() = runBlocking<Unit> {
        val h = ReminderHarness("2026-12-24T18:00")
        val id = h.remind("Call the bank", at = "2026-12-24T18:30")
        h.notifier.whenShown = { runBlocking { h.tasks.updateAlert(id) { TaskLifecycle.snooze(it, h.clock.now().plusSeconds(600)).alert } } }
        h.ring()
        assertThat(h.notifier.visible).isEmpty()
        assertThat(h.nextAlarm).isEqualTo("2026-12-24T18:40")

        h.notifier.whenShown = { runBlocking { h.tasks.delete(id) } }
        h.ring()
        assertThat(h.notifier.visible).isEmpty()
        assertThat(h.nextAlarm).isNull()
    }

    @Test fun `a habit checked in the very moment its reminder appears leaves nothing behind`() = runBlocking<Unit> {
        val h = ReminderHarness("2026-12-24T18:00")
        val id = h.habitActions.create(habit(h, 1, LocalTime.of(19, 0)))
        h.notifier.whenShown = { runBlocking { h.habits.setCount(id, h.clock.today(), 1) } }
        h.ring()
        assertThat(h.notifier.habitAlerts).hasSize(1)
        assertThat(h.notifier.visibleHabits).isEmpty()
        assertThat(h.nextAlarm).isEqualTo("2026-12-25T19:00")
    }

    @Test fun `a moment still equals itself after it has been saved`() {
        val now = AppClock.System.now()
        assertThat(Instant.ofEpochMilli(now.toEpochMilli())).isEqualTo(now)
    }

    @Test fun `parallel triggers never alert twice`() = runBlocking<Unit> {
        val h = ReminderHarness("2026-12-24T18:00")
        h.remind("Study", at = "2026-12-24T19:00")
        h.clock.set("2026-12-24T19:00")
        withContext(Dispatchers.Default) { List(25) { async { h.engine.sync() } }.awaitAll() }
        assertThat(h.notifier.alerts).hasSize(1)
    }

    @Test fun `seven in the evening means seven wherever the user is`() = runBlocking<Unit> {
        val h = ReminderHarness("2026-12-24T10:00")
        h.remind("Dinner", at = "2026-12-24T19:00")
        val inBerlin = h.alarms.next!!
        h.clock.travelTo(ZoneId.of("America/New_York"))
        h.engine.sync()
        assertThat(h.nextAlarm).isEqualTo("2026-12-24T19:00")
        assertThat(Duration.between(inBerlin, h.alarms.next)).isEqualTo(Duration.ofHours(6))
    }

    @Test fun `an ignored daily task alerts for today and logs the days it missed`() = runBlocking<Unit> {
        val h = ReminderHarness("2026-12-20T08:00")
        val id = h.remind("Vitamins", at = "2026-12-20T09:00", recurrence = Recurrence.daily())
        h.ring()
        h.clock.set("2026-12-23T09:00")
        h.killProcess()
        h.engine.sync()

        assertThat(h.notifier.alerts).hasSize(2)
        assertThat(h.notifier.visible).containsExactly(id)
        val details = h.tasks.findDetails(id)!!
        assertThat(details.task.due!!.date).isEqualTo(LocalDate.parse("2026-12-23"))
        assertThat(details.log.map { it.outcome }).containsExactly(Outcome.MISSED, Outcome.MISSED, Outcome.MISSED)
    }

    @Test fun `completing a repeating task sets the alarm for its next occurrence`() = runBlocking<Unit> {
        val h = ReminderHarness("2026-12-24T18:00")
        val id = h.remind("Call mum", at = "2026-12-24T19:00", recurrence = Recurrence.weekly())
        h.ring()
        h.taskActions.complete(id)
        assertThat(h.nextAlarm).isEqualTo("2026-12-31T19:00")
        assertThat(h.tasks.find(id)!!.isActive).isTrue()
    }

    @Test fun `heads-up first, then the reminder itself`() = runBlocking<Unit> {
        val h = ReminderHarness("2026-12-24T08:00")
        h.remind("Dentist", at = "2026-12-24T15:00", leadMinutes = listOf(60, 15))
        repeat(3) { h.ring() }
        assertThat(h.notifier.kinds).containsExactly(EARLY, EARLY, DUE).inOrder()
        assertThat(h.clock.local().toLocalTime()).isEqualTo(LocalTime.of(15, 0))
    }

    @Test fun `when several are due at once the most important is announced last`() = runBlocking<Unit> {
        val h = ReminderHarness("2026-12-24T18:00")
        h.remind("Urgent", at = "2026-12-24T19:00", priority = Priority.URGENT)
        h.remind("Low", at = "2026-12-24T19:00", priority = Priority.LOW)
        h.remind("High", at = "2026-12-24T19:00", priority = Priority.HIGH)
        h.ring()
        assertThat(h.notifier.alerts.map { it.task.title }).containsExactly("Low", "High", "Urgent").inOrder()
    }

    @Test fun `undo brings back the reminder it concerns and nothing else`() = runBlocking<Unit> {
        val h = ReminderHarness("2026-12-24T18:00")
        val first = h.remind("First", at = "2026-12-24T19:00")
        val second = h.remind("Second", at = "2026-12-24T19:00")
        h.ring()
        h.engine.dismissTask(second)
        val change = h.taskActions.complete(first)!!
        h.taskActions.undo(change)
        assertThat(h.notifier.visible).containsExactly(first)
        assertThat(h.tasks.find(first)!!.isActive).isTrue()
        assertThat(h.tasks.findDetails(first)!!.log).isEmpty()
    }

    @Test fun `undoing a delete restores the task and its alarm`() = runBlocking<Unit> {
        val h = ReminderHarness("2026-12-24T18:00")
        val id = h.remind("Precious", at = "2026-12-24T19:00")
        val deleted = h.taskActions.delete(id)!!
        assertThat(h.nextAlarm).isNull()
        h.taskActions.restore(deleted)
        assertThat(h.nextAlarm).isEqualTo("2026-12-24T19:00")
    }

    private suspend fun ReminderHarness.edit(id: Long, change: (TaskDraft) -> TaskDraft) {
        val original = TaskDraft.of(tasks.findDetails(id)!!)
        taskActions.edit(id, original, change(original))
    }

    @Test fun `renaming a waiting reminder does not reset it, moving it does`() = runBlocking<Unit> {
        val h = ReminderHarness("2026-12-24T18:00")
        val id = h.remind("Study", at = "2026-12-24T19:00")
        h.ring()
        h.edit(id) { it.copy(title = "Study maths") }
        // Still there with its new name, and it did not make another sound.
        assertThat(h.notifier.visible).containsExactly(id)
        assertThat(h.notifier.alerts.last().task.title).isEqualTo("Study maths")
        assertThat(h.notifier.alerts.map { it.isLoud }).containsExactly(true, false).inOrder()
        assertThat(h.nextAlarm).isEqualTo("2026-12-24T19:30")

        h.edit(id) { it.copy(times = listOf(LocalTime.of(21, 0))) }
        assertThat(h.notifier.visible).isEmpty()
        assertThat(h.nextAlarm).isEqualTo("2026-12-24T21:00")
        assertThat(h.notifier.alerts).hasSize(2)
    }

    @Test fun `renaming a postponed weekly task leaves its series alone`() = runBlocking<Unit> {
        val h = ReminderHarness("2026-12-20T17:00") // a Sunday
        val id = h.remind("Call mum", at = "2026-12-20T18:00", recurrence = Recurrence.weekly())
        h.taskActions.postpone(id, Slot(LocalDate.parse("2026-12-22"), LocalTime.of(20, 0)))
        h.edit(id) { it.copy(title = "Call mum and dad") }
        assertThat(h.nextAlarm).isEqualTo("2026-12-22T20:00")
        h.taskActions.complete(id)
        assertThat(h.nextAlarm).isEqualTo("2026-12-27T18:00")
    }

    @Test fun `a heads-up added too late does not go off on saving`() = runBlocking<Unit> {
        val h = ReminderHarness("2026-12-24T10:00")
        val id = h.remind("Dentist", at = "2026-12-24T15:00")
        h.clock.set("2026-12-24T14:30")
        h.edit(id) { it.copy(leadMinutes = listOf(60, 15)) }
        assertThat(h.notifier.alerts).isEmpty()
        assertThat(h.nextAlarm).isEqualTo("2026-12-24T14:45")
    }

    @Test fun `postponing moves the alarm and keeps the weekly rhythm`() = runBlocking<Unit> {
        val h = ReminderHarness("2026-12-20T17:00") // a Sunday
        val id = h.remind("Call mum", at = "2026-12-20T18:00", recurrence = Recurrence.weekly())
        h.ring()
        h.taskActions.postpone(id, Slot(LocalDate.parse("2026-12-22"), LocalTime.of(18, 0)))
        assertThat(h.nextAlarm).isEqualTo("2026-12-22T18:00")
        h.ring()
        h.taskActions.complete(id)
        assertThat(h.nextAlarm).isEqualTo("2026-12-27T18:00")
    }

    @Test fun `everything overdue can move to today in one go, and back`() = runBlocking<Unit> {
        val h = ReminderHarness("2026-12-20T08:00")
        val morning = h.remind("Morning", at = "2026-12-20T09:00", repeatMinutes = 0)
        val evening = h.remind("Evening", at = "2026-12-20T20:00", repeatMinutes = 0)
        h.clock.set("2026-12-24T12:00")
        h.engine.sync()
        val changes = h.taskActions.moveOverdue(h.clock.today())
        assertThat(h.tasks.find(morning)!!.due).isEqualTo(Slot(LocalDate.parse("2026-12-24")))
        assertThat(h.tasks.find(evening)!!.due).isEqualTo(Slot(LocalDate.parse("2026-12-24"), LocalTime.of(20, 0)))
        h.taskActions.undoAll(changes)
        assertThat(h.tasks.find(evening)!!.due).isEqualTo(Slot(LocalDate.parse("2026-12-20"), LocalTime.of(20, 0)))
    }

    @Test fun `reopening a finished task puts it back without an instant alert`() = runBlocking<Unit> {
        val h = ReminderHarness("2026-12-24T18:00")
        val id = h.remind("Report", at = "2026-12-24T19:00")
        h.ring()
        h.taskActions.complete(id)
        val details = h.tasks.findDetails(id)!!
        h.clock.advance(Duration.ofMinutes(10))
        h.taskActions.reopen(LoggedTask(details.log.single(), details.task))
        assertThat(h.tasks.find(id)!!.isActive).isTrue()
        assertThat(h.notifier.visible).containsExactly(id)
        assertThat(h.notifier.alerts.map { it.isLoud }).containsExactly(true, false).inOrder()
        assertThat(h.nextAlarm).isEqualTo("2026-12-24T19:40")
    }

    @Test fun `tasks without a date never alert`() = runBlocking<Unit> {
        val h = ReminderHarness("2026-12-24T18:00")
        h.taskActions.create(Task(title = "Someday", categoryId = 1, createdAt = h.clock.now()), schedule = null)
        assertThat(h.nextAlarm).isNull()
        assertThat(h.notifier.alerts).isEmpty()
    }

    // ---- Habits -------------------------------------------------------------------------------------------

    private fun habit(h: ReminderHarness, target: Int = 1, vararg times: LocalTime) = Habit(
        name = "Drink water", icon = "water", color = CategoryColor.BLUE, target = target, unit = "glasses",
        reminderTimes = times.toList(), startDate = h.clock.today(), createdAt = h.clock.now(),
    )

    @Test fun `habit reminders stop for the day once the goal is met`() = runBlocking<Unit> {
        val h = ReminderHarness("2026-12-24T08:00")
        val id = h.habitActions.create(habit(h, target = 2, LocalTime.of(10, 0), LocalTime.of(14, 0), LocalTime.of(18, 0)))
        h.ring()
        h.habitActions.checkIn(id)
        assertThat(h.notifier.visibleHabits).isEmpty()
        assertThat(h.nextAlarm).isEqualTo("2026-12-24T14:00")
        h.ring()
        h.habitActions.checkIn(id)
        assertThat(h.nextAlarm).isEqualTo("2026-12-25T10:00")
        assertThat(h.notifier.habitAlerts).hasSize(2)
    }

    @Test fun `habit reminders can be snoozed`() = runBlocking<Unit> {
        val h = ReminderHarness("2026-12-24T08:00")
        val id = h.habitActions.create(habit(h, target = 1, LocalTime.of(10, 0)))
        h.ring()
        h.habitActions.snooze(id, 20)
        assertThat(h.nextAlarm).isEqualTo("2026-12-24T10:20")
        h.ring()
        assertThat(h.notifier.habitAlerts).hasSize(2)
        assertThat(h.nextAlarm).isEqualTo("2026-12-25T10:00")
    }

    @Test fun `a habit reminder answered after midnight counts for its own day`() = runBlocking<Unit> {
        val h = ReminderHarness("2026-12-24T18:00")
        val id = h.habitActions.create(habit(h, target = 1, LocalTime.of(23, 0)))
        h.ring()
        h.clock.set("2026-12-25T00:20")
        repeat(2) { h.engine.sync() }
        assertThat(h.notifier.habitAlerts.map { it.day to it.isLoud }).containsExactly(DEC_24 to true, DEC_24 to false).inOrder()

        h.habitActions.checkIn(id, h.notifier.habitAlerts.last().day)
        assertThat(h.habits.find(id)!!.countByDate).containsExactly(DEC_24, 1)
        assertThat(h.notifier.visibleHabits).isEmpty()
        assertThat(h.nextAlarm).isEqualTo("2026-12-25T23:00")
    }

    @Test fun `a habit can be snoozed past midnight`() = runBlocking<Unit> {
        val h = ReminderHarness("2026-12-24T18:00")
        val id = h.habitActions.create(habit(h, target = 1, LocalTime.of(23, 50)))
        h.ring()
        h.habitActions.snooze(id, 15)
        assertThat(h.notifier.visibleHabits).isEmpty()
        assertThat(h.nextAlarm).isEqualTo("2026-12-25T00:05")
        h.ring()
        assertThat(h.notifier.habitAlerts.map { it.day to it.isLoud }).containsExactly(DEC_24 to true, DEC_24 to true).inOrder()
        assertThat(h.nextAlarm).isEqualTo("2026-12-25T23:50")
    }

    @Test fun `a habit reminder also survives a restart, unless it was swiped away`() = runBlocking<Unit> {
        val h = ReminderHarness("2026-12-24T08:00")
        val id = h.habitActions.create(habit(h, target = 8, LocalTime.of(10, 0), LocalTime.of(14, 0)))
        h.ring()
        h.notifier.cancelAll()
        h.killProcess()
        repeat(2) { h.engine.sync() }
        assertThat(h.notifier.habitAlerts.map { it.isLoud }).containsExactly(true, false).inOrder()
        assertThat(h.notifier.visibleHabits).containsExactly(id)

        h.engine.dismissHabit(id)
        h.killProcess()
        h.engine.sync()
        assertThat(h.notifier.visibleHabits).isEmpty()
        h.ring()
        assertThat(h.notifier.visibleHabits).containsExactly(id)

        // One glass is an answer too, even though the goal is still far away.
        h.habitActions.checkIn(id)
        assertThat(h.notifier.visibleHabits).isEmpty()
        assertThat(h.notifier.habitAlerts).hasSize(3)
    }

    @Test fun `correcting the record of a habit neither sets off nor removes a reminder`() = runBlocking<Unit> {
        val h = ReminderHarness("2026-12-23T08:00")
        val id = h.habitActions.create(habit(h, target = 1, LocalTime.of(10, 0)))
        h.habitActions.checkIn(id)
        h.clock.set("2026-12-23T15:00")
        h.habitActions.setCount(id, h.clock.today(), 0)
        assertThat(h.notifier.habitAlerts).isEmpty()
        assertThat(h.nextAlarm).isEqualTo("2026-12-24T10:00")

        h.ring()
        h.habitActions.setCount(id, h.clock.today().minusDays(1), 1)
        assertThat(h.notifier.visibleHabits).containsExactly(id)
        assertThat(h.notifier.habitAlerts).hasSize(1)
    }

    @Test fun `a habit reminder missed overnight still arrives`() = runBlocking<Unit> {
        val h = ReminderHarness("2026-12-24T18:00")
        val id = h.habitActions.create(habit(h, target = 1, LocalTime.of(23, 0)))
        h.clock.set("2026-12-25T07:00")
        h.engine.sync()
        assertThat(h.notifier.habitAlerts.single().day).isEqualTo(DEC_24)
        h.habitActions.delete(id)
        assertThat(h.notifier.visibleHabits).isEmpty()
        assertThat(h.nextAlarm).isNull()
    }

    // ---- Briefings ----------------------------------------------------------------------------------------

    @Test fun `the morning briefing sums up the day once`() = runBlocking<Unit> {
        val h = ReminderHarness("2026-12-23T21:00", Settings(eveningReview = false, userName = "Sam"))
        h.remind("Dentist", at = "2026-12-24T15:00")
        h.remind("Gym", at = "2026-12-24T18:00")
        h.ring()
        h.engine.sync()
        val briefing = h.notifier.briefings.single()
        assertThat(briefing.title).isEqualTo("Good morning, Sam")
        assertThat(briefing.summary).isEqualTo("2 tasks today")
        assertThat(briefing.lines).containsExactly("3:00 PM  Dentist", "6:00 PM  Gym").inOrder()
        assertThat(h.nextAlarm).isEqualTo("2026-12-24T15:00")
    }

    @Test fun `no briefing when it would be hours late or has nothing to say`() = runBlocking<Unit> {
        val h = ReminderHarness("2026-12-23T21:00", Settings())
        h.clock.set("2026-12-24T08:00")
        h.engine.sync()
        assertThat(h.notifier.briefings).isEmpty()
        h.remind("Dentist", at = "2026-12-25T15:00")
        h.clock.set("2026-12-25T13:00")
        h.engine.sync()
        assertThat(h.notifier.briefings).isEmpty()
    }

    private companion object {
        val DEC_24: LocalDate = LocalDate.parse("2026-12-24")
    }
}
