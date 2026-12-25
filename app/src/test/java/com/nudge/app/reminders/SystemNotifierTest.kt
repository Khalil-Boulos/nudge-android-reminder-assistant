package com.nudge.app.reminders

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.media.AudioAttributes
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.nudge.app.domain.format.Formats
import com.nudge.app.domain.model.CategoryColor
import com.nudge.app.domain.model.Habit
import com.nudge.app.domain.model.HabitEntry
import com.nudge.app.domain.model.HabitWithEntries
import com.nudge.app.domain.model.Priority
import com.nudge.app.domain.model.Slot
import com.nudge.app.domain.model.SoundChoice
import com.nudge.app.domain.model.Task
import com.nudge.app.domain.model.VibrationStyle
import com.nudge.app.domain.reminder.AlertKind
import com.nudge.app.domain.settings.Settings
import com.nudge.app.testing.FakeClock
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowNotificationManager
import org.robolectric.shadows.ShadowSystemClock

@RunWith(AndroidJUnit4::class)
class SystemNotifierTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val clock = FakeClock("2026-12-24T19:00")
    private val channels = NotificationChannels(context)
    private val notifier = SystemNotifier(context, channels, clock, mayTakeOverScreen = { true }) { Formats() }
    private val settings = Settings()

    private fun task(id: Long = 7, priority: Priority = Priority.MEDIUM, time: LocalTime? = LocalTime.of(19, 0)) = Task(
        id = id, title = "Pay the internet bill", description = "Account 4471", categoryId = 1, priority = priority,
        due = Slot(LocalDate.parse("2026-12-24"), time), createdAt = clock.now(),
    )

    private fun shown(id: Int = 7): Notification = manager.activeNotifications.single { it.tag == "task" && it.id == id }.notification
    private val Notification.title get() = extras.getString(Notification.EXTRA_TITLE)
    private val Notification.text get() = extras.getCharSequence(Notification.EXTRA_TEXT).toString()

    @Test fun `shows what, when, and three ways to answer`() {
        notifier.showTask(TaskAlert(task(), AlertKind.DUE, "Personal", listOf("Find the invoice" to false, "Log in" to true)), settings)
        val notification = shown()
        assertThat(notification.title).isEqualTo("Pay the internet bill")
        assertThat(notification.text).isEqualTo("Today, 7:00 PM")
        assertThat(notification.actions.map { it.title.toString() }).containsExactly("Done", "Snooze 10 min", "More").inOrder()
        val expanded = notification.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString()
        assertThat(expanded).isEqualTo("Today, 7:00 PM\nAccount 4471\n\u2022 Find the invoice")
    }

    @Test fun `repeating a reminder replaces the notification instead of adding one`() {
        repeat(3) { notifier.showTask(TaskAlert(task(), AlertKind.REPEAT, "Personal"), settings) }
        notifier.showTask(TaskAlert(task(id = 8), AlertKind.DUE, "Personal"), settings)
        notifier.updateSummary(settings)
        assertThat(manager.activeNotifications.map { it.tag }).containsExactly("task", "task", "summary")
        assertThat(shown().text).isEqualTo("Still waiting. Due at 7:00 PM")
    }

    @Test fun `with too many reminders for Android the least important make room`() {
        val urgent = (1L..3L).map { task(id = it, priority = Priority.URGENT) }
        val low = (10L..40L).map { task(id = it, priority = Priority.LOW) }
        (urgent + low).forEach { notifier.showTask(TaskAlert(it, AlertKind.DUE, "Personal"), settings) }
        notifier.updateSummary(settings)

        val visible = manager.activeNotifications.filter { it.tag == "task" }.map { it.id.toLong() }
        assertThat(visible).hasSize(SystemNotifier.MAX_VISIBLE)
        assertThat(visible).containsAtLeast(1L, 2L, 3L, 40L)
        assertThat(manager.activeNotifications.single { it.tag == "summary" }.notification.title).isEqualTo("20+ reminders waiting")
    }

    @Test fun `an unimportant reminder never pushes out a more important one`() {
        repeat(SystemNotifier.MAX_VISIBLE) { notifier.showTask(TaskAlert(task(id = it + 1L, priority = Priority.HIGH), AlertKind.DUE, "Personal"), settings) }
        notifier.showTask(TaskAlert(task(id = 99, priority = Priority.LOW), AlertKind.DUE, "Personal"), settings)
        val visible = manager.activeNotifications.filter { it.tag == "task" }.map { it.id }
        assertThat(visible).containsExactlyElementsIn(1..SystemNotifier.MAX_VISIBLE)
    }

    @Test fun `the group header leaves together with the last reminder`() {
        notifier.showTask(TaskAlert(task(), AlertKind.DUE, "Personal"), settings)
        notifier.updateSummary(settings)
        notifier.cancelTask(7)
        notifier.updateSummary(settings)
        assertThat(manager.activeNotifications).isEmpty()
    }

    @Test fun `putting reminders back never pushes out others of the same importance`() {
        val due = (1L..25L).map { task(id = it) }
        due.forEach { notifier.showTask(TaskAlert(it, AlertKind.DUE, "Personal"), settings) }
        val before = notifier.visibleTasks().keys
        due.filter { it.id !in before }.forEach { notifier.showTask(TaskAlert(it, AlertKind.REPEAT, "Personal", isLoud = false), settings) }
        assertThat(notifier.visibleTasks().keys).isEqualTo(before)
        notifier.showTask(TaskAlert(task(id = 30, priority = Priority.HIGH), AlertKind.REPEAT, "Personal", isLoud = false), settings)
        assertThat(notifier.visibleTasks()).containsKey(30L)
        assertThat(notifier.visibleTasks()).hasSize(SystemNotifier.MAX_VISIBLE)
    }

    @Test fun `the most important reminder comes first, then the latest`() {
        fun show(id: Long, priority: Priority) = notifier.showTask(TaskAlert(task(id, priority), AlertKind.DUE, "Personal"), settings)
        show(1, Priority.HIGH)
        clock.advance(Duration.ofMinutes(1))
        show(2, Priority.LOW)
        show(3, Priority.HIGH)
        show(4, Priority.URGENT)
        assertThat(manager.activeNotifications.sortedBy { it.notification.sortKey }.map { it.id }).containsExactly(4, 3, 1, 2).inOrder()
    }

    @Test fun `a habit reminder asks about the day it belongs to`() {
        val day = LocalDate.parse("2026-12-24")
        fun showOn(date: String, target: Int, count: Int = 0): Notification {
            clock.set("${date}T10:00")
            val habit = Habit(id = 3, name = "Read", icon = "book", color = CategoryColor.TEAL, target = target, startDate = day, createdAt = clock.now())
            notifier.showHabit(HabitAlert(HabitWithEntries(habit, listOf(HabitEntry(3, day, count))), day), settings)
            return manager.activeNotifications.single { it.tag == "habit" }.notification
        }
        assertThat(showOn("2026-12-24", target = 1).text).isEqualTo("Time to check in")
        assertThat(showOn("2026-12-24", target = 8, count = 3).text).isEqualTo("3 of 8 done, 5 to go")
        assertThat(showOn("2026-12-25", target = 1).text).isEqualTo("Did you do it yesterday?")
        assertThat(showOn("2026-12-25", target = 8, count = 3).text).isEqualTo("3 of 8 done yesterday")
        val later = showOn("2026-12-27", target = 1)
        assertThat(later.text).isEqualTo("Did you do it on Thu 24 Dec?")
        assertThat(shadowOf(later.actions.first().actionIntent).savedIntent.dataString).isEqualTo("nudge://habit/3?day=2026-12-24")
    }

    @Test fun `a daily summary leaves with its day, a reminder never does by itself`() {
        fun hoursShown(): Long {
            notifier.showBriefing(Briefing(Briefing.Kind.EVENING, "Before you wrap up", "1 task still open", listOf("Dentist")), settings)
            return Duration.ofMillis(manager.activeNotifications.single { it.tag == "briefing" }.notification.timeoutAfter).toHours()
        }
        clock.set("2026-12-24T08:00")
        assertThat(hoursShown()).isEqualTo(16)
        clock.set("2026-12-24T23:30")
        assertThat(hoursShown()).isEqualTo(3)
        notifier.showTask(TaskAlert(task(), AlertKind.DUE, "Personal"), settings)
        assertThat(shown().timeoutAfter).isEqualTo(0)
    }

    @Test fun `a reminder shown yesterday is out of date`() {
        notifier.showTask(TaskAlert(task(), AlertKind.DUE, "Personal"), settings)
        clock.set("2026-12-24T23:59")
        assertThat(notifier.visibleTasks()).containsExactly(7L, Presence.QUIET)
        clock.set("2026-12-25T00:00")
        assertThat(notifier.visibleTasks()).containsExactly(7L, Presence.OUTDATED)
        notifier.showTask(TaskAlert(task(), AlertKind.REPEAT, "Personal", isLoud = false), settings)
        assertThat(notifier.visibleTasks()).containsExactly(7L, Presence.QUIET)
        assertThat(shown().text).isEqualTo("Still waiting. Due yesterday at 7:00 PM")
    }

    @Config(shadows = [RecordingNotificationManager::class])
    @Test fun `every ring of an urgent reminder is new to Android, because only then it fills the screen`() {
        val due = TaskAlert(task(priority = Priority.URGENT), AlertKind.DUE, "Health", keepsRinging = true)
        notifier.showTask(due, settings)
        RecordingNotificationManager.log.clear()
        notifier.showTask(due.copy(kind = AlertKind.REPEAT), settings)
        assertThat(RecordingNotificationManager.log).containsExactly("remove task/7", "show task/7").inOrder()
        assertThat(shown().fullScreenIntent).isNotNull()

        // Without a full screen, one simply replaces the other.
        RecordingNotificationManager.log.clear()
        notifier.showTask(due, settings.copy(fullScreenUrgent = false))
        assertThat(RecordingNotificationManager.log).containsExactly("show task/7")
    }

    private val header: String? get() = manager.activeNotifications.singleOrNull { it.tag == "summary" }?.notification?.title

    @Test fun `a reminder just shown counts, even if Android has not caught up yet`() {
        notifier.showTask(TaskAlert(task(), AlertKind.DUE, "Personal"), settings)
        notifier.showTask(TaskAlert(task(id = 8, priority = Priority.URGENT), AlertKind.DUE, "Personal", keepsRinging = true), settings)
        // What Android's list looks like while it is still working on the second one.
        manager.cancel("task", 8)
        assertThat(notifier.visibleTasks()).containsExactly(7L, Presence.QUIET, 8L, Presence.RINGING)
        repeat(2) { notifier.updateSummary(settings) }
        assertThat(header).isEqualTo("2 reminders waiting")

        // Some seconds later it is not lagging anymore; the reminder really is gone.
        ShadowSystemClock.advanceBy(Duration.ofMillis(SystemNotifier.SETTLING_MILLIS + 1))
        assertThat(notifier.visibleTasks()).containsExactly(7L, Presence.QUIET)
        notifier.updateSummary(settings)
        assertThat(header).isEqualTo("1 reminder waiting")
    }

    @Test fun `a reminder just removed is gone, even if Android has not caught up yet`() {
        notifier.showTask(TaskAlert(task(), AlertKind.DUE, "Personal"), settings)
        notifier.showTask(TaskAlert(task(id = 8), AlertKind.DUE, "Personal"), settings)
        val old = shown()
        notifier.cancelTask(7)
        manager.notify("task", 7, old)
        assertThat(notifier.visibleTasks()).containsExactly(8L, Presence.QUIET)
        notifier.updateSummary(settings)
        assertThat(header).isEqualTo("1 reminder waiting")

        notifier.cancelAll()
        manager.notify("task", 7, old)
        notifier.updateSummary(settings)
        assertThat(header).isNull()
    }

    @Test fun `while notifications are switched off nothing counts as shown`() {
        shadowOf(manager).setNotificationsEnabled(false)
        notifier.showTask(TaskAlert(task(), AlertKind.DUE, "Personal"), settings)
        manager.cancel("task", 7)
        assertThat(notifier.visibleTasks()).isEmpty()
    }

    @Test fun `urgent reminders take over the screen and ring until answered`() {
        notifier.showTask(TaskAlert(task(priority = Priority.URGENT), AlertKind.DUE, "Health", keepsRinging = true), settings)
        val notification = shown()
        assertThat(notification.fullScreenIntent).isNotNull()
        assertThat(notification.category).isEqualTo(NotificationCompat.CATEGORY_ALARM)
        assertThat(notification.flags and Notification.FLAG_INSISTENT).isNotEqualTo(0)
        assertThat(notifier.visibleTasks()).containsExactly(7L, Presence.RINGING)
        assertThat(notification.flags and Notification.FLAG_ONGOING_EVENT).isNotEqualTo(0)
        val channel = manager.getNotificationChannel(notification.channelId)
        assertThat(channel.audioAttributes.usage).isEqualTo(AudioAttributes.USAGE_ALARM)
        assertThat(channel.importance).isEqualTo(NotificationManager.IMPORTANCE_HIGH)
    }

    @Test fun `a new process still knows what is ringing`() {
        notifier.showTask(TaskAlert(task(priority = Priority.URGENT), AlertKind.DUE, "Health", keepsRinging = true), settings)
        val restarted = SystemNotifier(context, channels, clock, mayTakeOverScreen = { true }) { Formats() }
        assertThat(restarted.visibleTasks()).containsExactly(7L, Presence.RINGING)
        restarted.cancelTask(7)
        assertThat(restarted.visibleTasks()).isEmpty()
    }

    @Test fun `putting a reminder back after a restart is silent, even an urgent one`() {
        notifier.showTask(TaskAlert(task(priority = Priority.URGENT), AlertKind.REPEAT, "Health", isLoud = false), settings)
        val notification = shown()
        assertThat(notification.fullScreenIntent).isNull()
        assertThat(notification.flags and Notification.FLAG_INSISTENT).isEqualTo(0)
        assertThat(notifier.visibleTasks()).containsExactly(7L, Presence.QUIET)
        assertThat(notification.groupAlertBehavior).isEqualTo(Notification.GROUP_ALERT_SUMMARY)
    }

    @Test fun `hidden details stay off the lock screen`() {
        notifier.showTask(TaskAlert(task(), AlertKind.DUE, "Personal"), settings.copy(hideOnLockScreen = true))
        val notification = shown()
        assertThat(notification.visibility).isEqualTo(Notification.VISIBILITY_PRIVATE)
        assertThat(notification.publicVersion.title).isEqualTo("Reminder")
        assertThat(notification.publicVersion.text).doesNotContain("internet")
    }

    @Test fun `a heads-up says how much time is left`() {
        clock.set("2026-12-24T18:00")
        notifier.showTask(TaskAlert(task(), AlertKind.EARLY, "Personal"), settings)
        assertThat(shown().text).isEqualTo("In 1 hour, at 7:00 PM")
        // Alarms arrive a moment late; the text should not turn into "59 min".
        clock.set("2026-12-24T18:00:03")
        notifier.showTask(TaskAlert(task(), AlertKind.EARLY, "Personal"), settings)
        assertThat(shown().text).isEqualTo("In 1 hour, at 7:00 PM")
    }

    @Test fun `each sound and vibration gets its own channel, and going back finds the old one`() {
        val before = channels.forTask(Priority.HIGH, "nudge:marimba", VibrationStyle.DOUBLE, isCustom = false)
        val changed = channels.forTask(Priority.HIGH, "nudge:chime", VibrationStyle.DOUBLE, isCustom = false)
        assertThat(changed).isNotEqualTo(before)
        assertThat(channels.forTask(Priority.HIGH, "nudge:marimba", VibrationStyle.DOUBLE, isCustom = false)).isEqualTo(before)
        val channel = manager.getNotificationChannel(changed)
        assertThat(channel.sound.toString()).isEqualTo("android.resource://${context.packageName}/raw/chime")
        assertThat(channel.vibrationPattern).isEqualTo(VibrationPatterns.of(VibrationStyle.DOUBLE))
        val silent = manager.getNotificationChannel(channels.forTask(Priority.LOW, SoundChoice.SILENT, VibrationStyle.OFF, isCustom = true))
        assertThat(silent.sound).isNull()
        assertThat(silent.shouldVibrate()).isFalse()
    }

    @Test fun `changing sounds removes unused channels but never one that is showing a reminder`() {
        channels.refresh(settings)
        notifier.showTask(TaskAlert(task(priority = Priority.HIGH), AlertKind.DUE, null), settings)
        val inUse = shown().channelId
        val medium = channels.forTask(Priority.MEDIUM, settings.soundFor(Priority.MEDIUM), settings.vibrationFor(Priority.MEDIUM), false)
        channels.refresh(settings.copy(sounds = Priority.entries.associateWith { "nudge:glass" }))
        val ids = manager.notificationChannels.map { it.id }
        assertThat(ids).contains(inUse)
        assertThat(ids).doesNotContain(medium)
    }

    @Test fun `the buttons carry the task they belong to`() {
        notifier.showTask(TaskAlert(task(id = 7), AlertKind.DUE, null), settings)
        notifier.showTask(TaskAlert(task(id = 8), AlertKind.DUE, null), settings)
        val done = shown(7).actions[0].actionIntent
        val other = shown(8).actions[0].actionIntent
        assertThat(done).isNotEqualTo(other)
        assertThat(shadowOf(done).savedIntent.data.toString()).isEqualTo("nudge://task/7")
        assertThat(shadowOf(other).savedIntent.data.toString()).isEqualTo("nudge://task/8")
        assertThat(shadowOf(done).savedIntent.action).isEqualTo(ReminderActionReceiver.DONE)
        assertThat(shadowOf(done).flags and PendingIntent.FLAG_IMMUTABLE).isNotEqualTo(0)
    }
}

/** Remembers what was shown and removed, in this order. */
@Implements(NotificationManager::class)
class RecordingNotificationManager : ShadowNotificationManager() {
    @Implementation override fun notify(tag: String?, id: Int, notification: Notification?) {
        log += "show $tag/$id"
        super.notify(tag, id, notification)
    }

    @Implementation override fun cancel(tag: String?, id: Int) {
        log += "remove $tag/$id"
        super.cancel(tag, id)
    }

    companion object {
        val log = mutableListOf<String>()
    }
}
