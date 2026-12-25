package com.nudge.app.reminders

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.os.UserManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.nudge.app.NudgeApp
import com.nudge.app.domain.model.CategoryColor
import com.nudge.app.domain.model.Habit
import com.nudge.app.domain.model.Schedule
import com.nudge.app.domain.model.Task
import com.nudge.app.domain.model.TaskStatus
import com.nudge.app.domain.settings.Settings
import com.nudge.app.testing.shutDown
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneOffset
import java.util.TimeZone
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** The real app object, database, alarms and notifications, driven the way Android drives them. */
@RunWith(AndroidJUnit4::class)
@Config(application = NudgeApp::class)
class ReceiversTest {
    private val app: NudgeApp = ApplicationProvider.getApplicationContext()
    private val container = app.container
    private val notifications = app.getSystemService(NotificationManager::class.java)
    private val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))

    @Before fun quietAssistant() = runBlocking {
        container.settings.update { Settings(morningBriefing = false, eveningReview = false, quietHoursEnabled = false) }
    }

    @After fun stop() = container.shutDown()

    private fun waitUntil(what: String, condition: () -> Boolean) {
        val deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos()
        while (!condition()) {
            check(System.nanoTime() < deadline) { "Timed out waiting until $what" }
            ShadowLooper.idleMainLooper()
            Thread.sleep(10)
        }
    }

    private fun visibleTasks() = notifications.activeNotifications.filter { it.tag == "task" }.map { it.id.toLong() }

    /** A task that became due a minute ago. */
    private fun dueTask(title: String = "Take the cake out"): Long = runBlocking {
        val due = container.clock.local().minusMinutes(1)
        container.taskActions.create(
            Task(title = title, categoryId = 1, createdAt = Instant.now()),
            Schedule(due.toLocalDate(), listOf(due.toLocalTime().withSecond(0).withNano(0))),
        )
    }

    @Test fun `the Done button finishes the task and clears the notification`() {
        val id = dueTask()
        waitUntil("the reminder shows") { visibleTasks() == listOf(id) }
        notifications.activeNotifications.single { it.tag == "task" }.notification.actions[0].actionIntent.send()
        waitUntil("the task is done") { runBlocking { container.tasks.find(id)!!.status == TaskStatus.COMPLETED } }
        waitUntil("the notification is gone") { visibleTasks().isEmpty() }
    }

    @Test fun `the Done button of a habit counts for the day of its reminder`() {
        val today = container.clock.today()
        val yesterday = today.minusDays(1)
        // Its reminder came late yesterday, while the phone was off.
        val id = runBlocking {
            val since = container.clock.now().minus(Duration.ofDays(3))
            container.habits.create(
                Habit(
                    name = "Read", icon = "book", color = CategoryColor.TEAL, reminderTimes = listOf(LocalTime.of(23, 59)),
                    startDate = today.minusDays(3), createdAt = since,
                ),
            )
        }
        runBlocking { container.engine.sync() }
        fun shown() = notifications.activeNotifications.filter { it.tag == "habit" }
        waitUntil("the reminder shows") { shown().map { it.id.toLong() } == listOf(id) }
        assertThat(shown().single().notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString()).isEqualTo("Did you do it yesterday?")
        shown().single().notification.actions[0].actionIntent.send()
        waitUntil("the notification is gone") { shown().isEmpty() }
        assertThat(runBlocking { container.habits.find(id) }!!.countByDate).containsExactly(yesterday, 1)
    }

    @Test fun `the Snooze button hides the reminder and sets an alarm for later`() {
        val id = dueTask()
        waitUntil("the reminder shows") { visibleTasks() == listOf(id) }
        notifications.activeNotifications.single { it.tag == "task" }.notification.actions[1].actionIntent.send()
        waitUntil("the reminder is snoozed") { runBlocking { container.tasks.find(id)!!.alert.snoozedUntil != null } }
        waitUntil("the notification is gone") { visibleTasks().isEmpty() }
        waitUntil("the alarm is about ten minutes away") {
            val minutes = (alarms.peekNextScheduledAlarm()!!.triggerAtMs - System.currentTimeMillis()) / 60_000.0
            minutes in 9.0..10.1
        }
    }

    @Test fun `a reminder swiped away is not put back`() {
        val id = dueTask()
        waitUntil("the reminder shows") { visibleTasks() == listOf(id) }
        val swiped = notifications.activeNotifications.single { it.tag == "task" }.notification.deleteIntent
        notifications.cancel("task", id.toInt())
        swiped.send()
        waitUntil("Nudge knows") { runBlocking { container.tasks.find(id)!!.alert.isDismissed } }
        runBlocking { repeat(2) { container.engine.sync() } }
        assertThat(visibleTasks()).isEmpty()
        assertThat(notifications.activeNotifications.map { it.tag }).doesNotContain("summary")
    }

    @Test fun `after a restart the alarm and the waiting reminders come back`() {
        val id = dueTask()
        waitUntil("the reminder shows") { visibleTasks() == listOf(id) }
        notifications.cancelAll()
        app.getSystemService(AlarmManager::class.java).cancel(alarms.peekNextScheduledAlarm()!!.operation!!)
        assertThat(alarms.peekNextScheduledAlarm()).isNull()

        app.sendBroadcast(Intent(Intent.ACTION_BOOT_COMPLETED).setPackage(app.packageName))

        waitUntil("the reminder is back") { visibleTasks() == listOf(id) }
        waitUntil("the alarm is set") { alarms.peekNextScheduledAlarm() != null }
    }

    /** Keeps the app from getting anything done meanwhile, like a phone that is far too busy. */
    private fun whileOverloaded(block: () -> Unit) {
        val end = CountDownLatch(1)
        repeat(4 * Runtime.getRuntime().availableProcessors() + 4) { container.scope.launch { end.await() } }
        try { block() } finally { end.countDown() }
    }

    @Test fun `there is always a next alarm, even if Android stops the app before it is done`() {
        val id = dueTask()
        waitUntil("the reminder shows") { visibleTasks() == listOf(id) }
        waitUntil("the follow-up alarm is set") { alarms.peekNextScheduledAlarm() != null }
        val events = listOf(Intent(app, AlarmReceiver::class.java), Intent(Intent.ACTION_BOOT_COMPLETED), Intent(Intent.ACTION_MY_PACKAGE_REPLACED))
        for (event in events) {
            app.getSystemService(AlarmManager::class.java).cancel(alarms.peekNextScheduledAlarm()!!.operation!!)
            whileOverloaded {
                app.sendBroadcast(event.setPackage(app.packageName))
                ShadowLooper.idleMainLooper()
                // The fallback, unless work from the start of the app has only just finished and set the follow-up.
                val minutes = (alarms.peekNextScheduledAlarm()!!.triggerAtMs - System.currentTimeMillis()) / 60_000.0
                assertWithMessage("minutes until the next alarm: $minutes").that(minutes in 4.5..5.5 || minutes in 29.0..30.5).isTrue()
            }
            waitUntil("the follow-up takes its place") { alarms.peekNextScheduledAlarm()!!.triggerAtMs - System.currentTimeMillis() > 20 * 60_000 }
        }
    }

    @Test fun `changing the time zone moves the alarm`() {
        val due = container.clock.local().plusHours(3).withSecond(0).withNano(0)
        runBlocking {
            container.taskActions.create(
                Task(title = "Dinner", categoryId = 1, createdAt = Instant.now()), Schedule(due.toLocalDate(), listOf(due.toLocalTime())),
            )
        }
        waitUntil("the alarm is set") { alarms.peekNextScheduledAlarm() != null }
        val before = alarms.peekNextScheduledAlarm()!!.triggerAtMs
        val original = TimeZone.getDefault()
        try {
            // Two hours further west, so the same wall-clock time comes two hours later.
            TimeZone.setDefault(TimeZone.getTimeZone(ZoneOffset.ofTotalSeconds(original.getOffset(before) / 1000 - 2 * 3600)))
            app.sendBroadcast(Intent(Intent.ACTION_TIMEZONE_CHANGED).setPackage(app.packageName))
            waitUntil("the alarm has moved by two hours") { alarms.peekNextScheduledAlarm()?.triggerAtMs == before + 2 * 3_600_000 }
        } finally {
            TimeZone.setDefault(original)
        }
    }

    @Test fun `before the first unlock a neutral notice stands in for the reminder`() {
        val users = shadowOf(app.getSystemService(UserManager::class.java))
        val id = dueTask("Something private")
        waitUntil("the reminder shows") { visibleTasks() == listOf(id) }
        waitUntil("the follow-up alarm is set") { alarms.peekNextScheduledAlarm() != null }
        notifications.cancelAll()
        users.setUserUnlocked(false)

        waitUntil("the notice shows") {
            // As if the phone had been off for a while. Repeated because the app may still be saving the real times.
            container.lockedReminders.remember(listOf(Instant.now().minusSeconds(60), Instant.now().plusSeconds(3600)))
            app.sendBroadcast(Intent(Intent.ACTION_LOCKED_BOOT_COMPLETED).setPackage(app.packageName))
            ShadowLooper.idleMainLooper()
            notifications.activeNotifications.any { it.tag == "locked" }
        }
        val notice = notifications.activeNotifications.single { it.tag == "locked" }.notification
        assertThat(notice.extras.getString("android.title")).isEqualTo("A reminder is waiting")
        assertThat(notice.toString() + notice.extras).doesNotContain("private")

        users.setUserUnlocked(true)
        app.sendBroadcast(Intent(Intent.ACTION_BOOT_COMPLETED).setPackage(app.packageName))
        waitUntil("the real reminder takes over") { visibleTasks() == listOf(id) && notifications.activeNotifications.none { it.tag == "locked" } }
    }
}
