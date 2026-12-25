package com.nudge.app.testing

import androidx.test.core.app.ApplicationProvider
import com.nudge.app.data.db.NudgeDatabase
import com.nudge.app.data.repository.CategoryRepository
import com.nudge.app.data.repository.HabitRepository
import com.nudge.app.data.repository.TaskRepository
import com.nudge.app.domain.AppClock
import com.nudge.app.domain.model.Priority
import com.nudge.app.domain.model.Recurrence
import com.nudge.app.domain.model.Schedule
import com.nudge.app.domain.model.Task
import com.nudge.app.domain.reminder.AlertKind
import com.nudge.app.domain.settings.Settings
import com.nudge.app.reminders.AlarmScheduler
import com.nudge.app.reminders.Briefing
import com.nudge.app.reminders.HabitActions
import com.nudge.app.reminders.HabitAlert
import com.nudge.app.reminders.LockedReminders
import com.nudge.app.reminders.Presence
import com.nudge.app.reminders.ReminderEngine
import com.nudge.app.reminders.ReminderNotifier
import com.nudge.app.reminders.TaskActions
import com.nudge.app.reminders.TaskAlert
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime

class FakeAlarms : AlarmScheduler {
    var next: Instant? = null
    var isUrgent = false

    override fun schedule(at: Instant, isUrgent: Boolean) {
        next = at
        this.isUrgent = isUrgent
    }

    override fun cancel() {
        next = null
    }
}

/** Remembers what was announced ([alerts]) and what is still on screen ([visible]). */
class FakeNotifier(private val clock: AppClock) : ReminderNotifier {
    val alerts = mutableListOf<TaskAlert>()
    val habitAlerts = mutableListOf<HabitAlert>()
    val briefings = mutableListOf<Briefing>()
    val visible = mutableSetOf<Long>()
    val visibleHabits = mutableSetOf<Long>()
    val ringing = mutableSetOf<Long>()
    private val shownOn = mutableMapOf<Long, LocalDate>()
    private val habitShownOn = mutableMapOf<Long, LocalDate>()

    /** Showing this task fails, the way a system service sometimes does. */
    var brokenTask: Long? = null

    /** What the user does the very moment a reminder appears. */
    var whenShown: () -> Unit = {}

    override fun showTask(alert: TaskAlert, settings: Settings) {
        check(alert.task.id != brokenTask) { "The notification could not be shown" }
        alerts += alert
        visible += alert.task.id
        shownOn[alert.task.id] = clock.today()
        if (alert.keepsRinging) ringing += alert.task.id else ringing -= alert.task.id
        whenShown()
    }

    override fun showHabit(alert: HabitAlert, settings: Settings) {
        val id = alert.habit.habit.id
        habitAlerts += alert
        visibleHabits += id
        habitShownOn[id] = clock.today()
        whenShown()
    }

    override fun showBriefing(briefing: Briefing, settings: Settings) {
        briefings += briefing
    }

    override fun showTest(settings: Settings) = Unit
    override fun visibleTasks() = visible.associateWith { id ->
        if (id in ringing) Presence.RINGING else if (shownOn[id] != clock.today()) Presence.OUTDATED else Presence.QUIET
    }
    override fun visibleHabits() = visibleHabits.associateWith { if (habitShownOn[it] != clock.today()) Presence.OUTDATED else Presence.QUIET }
    override fun cancelTask(id: Long) { visible -= id; ringing -= id }
    override fun cancelHabit(id: Long) { visibleHabits -= id }
    override fun cancelAll() { visible.clear(); visibleHabits.clear(); ringing.clear() }
    override fun updateSummary(settings: Settings) = Unit

    val kinds: List<AlertKind> get() = alerts.map { it.kind }
}

/** The complete reminder machinery on a real database, with only the clock, alarms and notifications faked. */
class ReminderHarness(start: String, settings: Settings = Settings(morningBriefing = false, eveningReview = false)) {
    val clock = FakeClock(start)
    private val db: NudgeDatabase = testDatabase()
    val settings = fakeSettings(settings)
    val tasks = TaskRepository(db)
    val habits = HabitRepository(db)
    private val categories = CategoryRepository(db)
    val alarms = FakeAlarms()
    val notifier = FakeNotifier(clock)
    val problems = mutableListOf<String>()
    var engine = newEngine()
        private set
    val taskActions get() = TaskActions(tasks, settings, engine, notifier, clock)
    val habitActions get() = HabitActions(habits, settings, engine, notifier, clock)

    private fun newEngine() = ReminderEngine(
        tasks, habits, categories, settings, alarms, notifier, LockedReminders(ApplicationProvider.getApplicationContext(), FakeAlarms()), clock,
        report = { what, _ -> problems += what },
    )

    /** Everything in memory is gone; only the database survives. */
    fun killProcess() {
        engine = newEngine()
    }

    /** Lets the pending system alarm go off. */
    suspend fun ring() {
        val at = checkNotNull(alarms.next) { "No alarm is set" }
        check(!at.isBefore(clock.now())) { "The alarm lies in the past" }
        clock.set(LocalDateTime.ofInstant(at, clock.zone()).toString())
        engine.sync()
    }

    suspend fun remind(
        title: String, at: String, priority: Priority = Priority.MEDIUM, recurrence: Recurrence? = null, leadMinutes: List<Int> = emptyList(),
        repeatMinutes: Int? = null,
    ): Long {
        val due = LocalDateTime.parse(at)
        val draft = Task(
            title = title, categoryId = 1, priority = priority, leadMinutes = leadMinutes, repeatMinutes = repeatMinutes, createdAt = clock.now(),
        )
        return taskActions.create(draft, Schedule(due.toLocalDate(), listOf(due.toLocalTime()), recurrence))
    }

    val nextAlarm: String? get() = alarms.next?.let { LocalDateTime.ofInstant(it, clock.zone()).toString() }
}
