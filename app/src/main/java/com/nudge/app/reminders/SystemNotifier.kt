package com.nudge.app.reminders

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.nudge.app.MainActivity
import com.nudge.app.R
import com.nudge.app.domain.AppClock
import com.nudge.app.domain.format.Formats
import com.nudge.app.domain.model.Priority
import com.nudge.app.domain.model.Slot
import com.nudge.app.domain.model.Task
import com.nudge.app.domain.reminder.AlertKind
import com.nudge.app.domain.settings.Settings
import com.nudge.app.ui.alert.AlertActivity
import com.nudge.app.ui.alert.ReminderOptionsActivity
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

/** Android notifications, one per task or habit. Tag and id identify the owner, which rules out duplicates. */
@SuppressLint("MissingPermission") // Without the permission Android drops the notification; the app shows how to fix that.
class SystemNotifier(
    private val context: Context,
    private val channels: NotificationChannels,
    private val clock: AppClock,
    private val mayTakeOverScreen: () -> Boolean = { canUseFullScreen(context) },
    private val formats: () -> Formats,
) : ReminderNotifier {

    private val manager = context.getSystemService(NotificationManager::class.java)

    /** A reminder on screen. The higher the [rank], the more important it is. The [stamp] is different each time one is shown. */
    private class Shown(val tag: String, val id: Long, val title: String, val rank: Int, val at: Long, val stamp: Long, val isRinging: Boolean)

    /**
     * Posting and cancelling are asynchronous. On a busy phone, right after a restart for example, the system's own list
     * lags behind by seconds. Until it has caught up, this is what counts: the reminder last shown, or null if removed.
     */
    private val unconfirmed = mutableMapOf<String, Change>()

    private class Change(val shown: Shown?, val at: Long = SystemClock.elapsedRealtime())

    override fun showTask(alert: TaskAlert, settings: Settings) {
        val task = alert.task
        val isUrgent = task.priority == Priority.URGENT
        val sound = task.sound ?: settings.soundFor(task.priority)
        val vibration = task.vibration ?: settings.vibrationFor(task.priority)
        val channel = channels.forTask(task.priority, sound, vibration, isCustom = task.sound != null || task.vibration != null)

        val text = timing(task, alert.kind)
        val open = alert.checklist.filter { !it.second }.map { "\u2022 ${it.first}" }
        val details = (listOf(text, task.description.trim()).filter { it.isNotEmpty() } + open.take(MAX_LINES)).joinToString("\n")
        val snooze = Formats().duration(settings.snoozeMinutes)

        val builder = base(channel, settings, "Reminder", isLoud = alert.isLoud)
            .setContentTitle(task.title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(details))
            .setSubText(if (isUrgent) "Urgent" else alert.categoryName)
            .setCategory(if (isUrgent) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(openTask(task.id))
            .setGroup(GROUP)
            .setOngoing(isUrgent)
            .addAction(0, "Done", action(ReminderActionReceiver.DONE, TASK, task.id))
            .addAction(0, "Snooze $snooze", action(ReminderActionReceiver.SNOOZE, TASK, task.id))
            .addAction(0, "More", options(task.id))
            .setDeleteIntent(action(ReminderActionReceiver.DISMISSED, TASK, task.id))
        dueMillis(task.due)?.let { builder.setWhen(it).setShowWhen(true) }

        if (isUrgent && alert.isLoud && alert.kind != AlertKind.EARLY && settings.fullScreenUrgent && mayTakeOverScreen()) {
            builder.setFullScreenIntent(fullScreen(task.id), true)
            // Android fills the screen only for a notification that was not there before, so a follow-up has to be a new one.
            cancelTask(task.id)
        }
        val insistent = if (alert.keepsRinging) Notification.FLAG_INSISTENT else 0
        post(TASK, task.id, task.title, task.priority, builder, alert.isLoud, insistent)
    }

    override fun showHabit(alert: HabitAlert, settings: Settings) {
        val habit = alert.habit.habit
        val done = alert.habit.countOn(alert.day)
        val today = clock.today()
        val text = if (alert.day < today) {
            val day = if (alert.day == today.minusDays(1)) "yesterday" else "on ${formats().day(alert.day, today)}"
            if (habit.target == 1) "Did you do it $day?" else "$done of ${habit.target} done $day"
        } else when {
            habit.target == 1 -> "Time to check in"
            done == 0 -> "Goal: ${habit.target} ${habit.unit.ifBlank { "times" }}"
            else -> "$done of ${habit.target} done, ${habit.target - done} to go"
        }
        val builder = base(channels.forHabits(settings), settings, "Habit reminder", alert.isLoud)
            .setContentTitle(habit.name)
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(open("nudge://habit/${habit.id}"))
            .setGroup(GROUP)
            .addAction(0, if (habit.target == 1) "Done" else "Add 1", action(ReminderActionReceiver.DONE, HABIT, habit.id, alert.day))
            .addAction(0, "Snooze ${Formats().duration(settings.snoozeMinutes)}", action(ReminderActionReceiver.SNOOZE, HABIT, habit.id))
            .setDeleteIntent(action(ReminderActionReceiver.DISMISSED, HABIT, habit.id))
        post(HABIT, habit.id, habit.name, Priority.MEDIUM, builder, alert.isLoud)
    }

    override fun showBriefing(briefing: Briefing, settings: Settings) {
        val style = NotificationCompat.InboxStyle()
        briefing.lines.take(MAX_LINES).forEach(style::addLine)
        val tomorrow = clock.today().plusDays(1).atStartOfDay(clock.zone()).toInstant()
        if (briefing.lines.size > MAX_LINES) style.setSummaryText("+${briefing.lines.size - MAX_LINES} more")
        val notification = base(channels.forBriefings(), settings, "Daily summary", isLoud = true)
            .setContentTitle(briefing.title)
            .setContentText(briefing.summary)
            .setStyle(style)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setContentIntent(open("nudge://home"))
            // It sums up this day only, so it leaves with it. One sent late in the evening stays a little longer.
            .setTimeoutAfter(maxOf(Duration.between(clock.now(), tomorrow), LEAST_SUMMARY_TIME).toMillis())
            .build()
        manager.notify("briefing", 0, notification)
    }

    override fun showTest(settings: Settings) {
        val channel = channels.forTask(Priority.HIGH, settings.soundFor(Priority.HIGH), settings.vibrationFor(Priority.HIGH), isCustom = false)
        val notification = base(channel, settings, "Test reminder", isLoud = true)
            .setContentTitle("It works")
            .setContentText("This is how Nudge will get your attention.")
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(open("nudge://home"))
            .setAutoCancel(true)
            .build()
        manager.notify("test", 0, notification)
    }

    override fun visibleTasks(): Map<Long, Presence> = visible(TASK)
    override fun visibleHabits(): Map<Long, Presence> = visible(HABIT)

    @Synchronized
    private fun visible(tag: String) = visible().values.filter { it.tag == tag }.associate { it.id to presence(it) }

    private fun presence(shown: Shown): Presence = when {
        shown.isRinging -> Presence.RINGING
        Instant.ofEpochMilli(shown.at).atZone(clock.zone()).toLocalDate() != clock.today() -> Presence.OUTDATED
        else -> Presence.QUIET
    }

    override fun cancelTask(id: Long) = cancel(TASK, id)
    override fun cancelHabit(id: Long) = cancel(HABIT, id)

    @Synchronized
    override fun cancelAll() {
        visible().keys.forEach { unconfirmed[it] = Change(null) }
        manager.cancelAll()
    }

    /**
     * The group header has to stay as long as any reminder does: cancelling it would make Android cancel
     * its children too. With a single child Android shows just that child.
     */
    @Synchronized
    override fun updateSummary(settings: Settings) {
        val children = visible()
        if (children.isEmpty()) {
            manager.cancel(SUMMARY, 0)
            return
        }
        val style = NotificationCompat.InboxStyle()
        if (!settings.hideOnLockScreen) children.values.sortedByDescending { it.rank }.take(MAX_LINES).forEach { style.addLine(it.title) }
        val summary = base(channels.forBriefings(), settings, "Reminders", isLoud = false)
            .setContentTitle((if (children.size < MAX_VISIBLE) Formats.plural(children.size, "reminder") else "$MAX_VISIBLE+ reminders") + " waiting")
            .setStyle(style)
            .setGroup(GROUP)
            .setGroupSummary(true)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .setContentIntent(open("nudge://home"))
            .build()
        manager.notify(SUMMARY, 0, summary)
    }

    // ---- Building blocks ----------------------------------------------------------------------------------

    private fun base(channel: String, settings: Settings, publicTitle: String, isLoud: Boolean): NotificationCompat.Builder {
        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(ContextCompat.getColor(context, R.color.brand))
            .setAutoCancel(false)
            .setSilent(!isLoud)
        if (settings.hideOnLockScreen) {
            val hidden = NotificationCompat.Builder(context, channel)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(ContextCompat.getColor(context, R.color.brand))
                .setContentTitle(publicTitle)
                .setContentText("Unlock to see the details")
                .build()
            builder.setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(hidden)
        } else {
            builder.setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        }
        return builder
    }

    @Synchronized
    private fun post(tag: String, id: Long, title: String, priority: Priority, builder: NotificationCompat.Builder, isLoud: Boolean, extraFlags: Int = 0) {
        val stamp = SystemClock.elapsedRealtimeNanos()
        val new = Shown(tag, id, title, priority.ordinal, clock.now().toEpochMilli(), stamp, extraFlags and Notification.FLAG_INSISTENT != 0)
        if (!makeRoomFor(new, isLoud)) return
        val notification = builder
            // Within the group: the most important first, then the newest. Android compares these as text.
            .setSortKey("${Priority.entries.size - new.rank}/${Long.MAX_VALUE - new.at}")
            .addExtras(Bundle().apply { putInt(RANK, new.rank); putLong(SHOWN_AT, new.at); putLong(STAMP, stamp) })
            .build()
        notification.flags = notification.flags or extraFlags
        manager.notify(tag, id.toInt(), notification)
        if (canShow(notification.channelId)) unconfirmed[key(tag, id)] = Change(new)
    }

    /** Android drops what the user has switched off, so it does not count as shown. */
    private fun canShow(channel: String): Boolean =
        manager.areNotificationsEnabled() && manager.getNotificationChannel(channel)?.importance != NotificationManager.IMPORTANCE_NONE

    /**
     * Beyond a fixed number per app, 25 on some versions, Android silently drops whatever comes last. So with that
     * many waiting, the least important one makes room, which may be [new] itself. It stays overdue in the app and
     * tries again with its next follow-up. One that is merely put back never replaces another of the same importance.
     */
    private fun makeRoomFor(new: Shown, isLoud: Boolean): Boolean {
        val others = visible() - key(new.tag, new.id)
        if (others.size < MAX_VISIBLE) return true
        val least = others.values.minWith(compareBy({ it.rank }, { it.at }))
        if (least.rank > new.rank || (least.rank == new.rank && !isLoud)) return false
        cancel(least.tag, least.id)
        return true
    }

    private fun visible(): Map<String, Shown> {
        val listed = manager.activeNotifications.filter { it.notification.group == GROUP && it.tag != SUMMARY }.map {
            val extras = it.notification.extras
            Shown(
                it.tag.orEmpty(), it.id.toLong(), extras.getCharSequence(Notification.EXTRA_TITLE).toString(),
                extras.getInt(RANK), extras.getLong(SHOWN_AT), extras.getLong(STAMP),
                isRinging = it.notification.flags and Notification.FLAG_INSISTENT != 0,
            )
        }.associateBy { key(it.tag, it.id) }
        unconfirmed.entries.removeIf { (key, change) ->
            val isConfirmed = change.shown != null && change.shown.stamp == listed[key]?.stamp
            isConfirmed || SystemClock.elapsedRealtime() - change.at > SETTLING_MILLIS
        }
        return buildMap {
            putAll(listed)
            unconfirmed.forEach { (key, change) -> if (change.shown != null) put(key, change.shown) else remove(key) }
        }
    }

    @Synchronized
    private fun cancel(tag: String, id: Long) {
        manager.cancel(tag, id.toInt())
        unconfirmed[key(tag, id)] = Change(null)
    }

    private fun key(tag: String, id: Long) = "$tag/${id.toInt()}"

    private fun timing(task: Task, kind: AlertKind): String {
        val due = task.due ?: return ""
        val format = formats()
        val today = clock.today()
        val at = format.slot(due, today)
        // Short, because a collapsed notification only shows the beginning.
        val since = if (due.time != null && due.date == today) "at ${format.time(due.time)}" else format.slotInSentence(due, today)
        val minutes = dueMillis(due)?.let { Duration.ofMillis(it - clock.now().toEpochMilli()).toMinutes() } ?: 0
        return when (kind) {
            AlertKind.EARLY -> if (due.time == null) "Coming up: $at" else "In ${format.duration(roundUp(minutes))}, at ${format.time(due.time)}"
            AlertKind.DUE -> at
            AlertKind.SNOOZE_OVER -> "Back from snooze. Due $since"
            AlertKind.REPEAT -> "Still waiting. Due $since"
        }
    }

    /** A heads-up fired a second late should still say "In 1 hour", not "In 59 min". */
    private fun roundUp(minutes: Long): Int = (minutes + 1).toInt().let { if (it % 5 == 0) it else minutes.toInt().coerceAtLeast(1) }

    private fun dueMillis(due: Slot?): Long? = due?.time?.let { due.date.atTime(it).atZone(clock.zone()).toInstant().toEpochMilli() }

    private fun openTask(id: Long) = open("nudge://task/$id")

    private fun open(uri: String): PendingIntent = PendingIntent.getActivity(
        context, 0,
        Intent(Intent.ACTION_VIEW, uri.toUri(), context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun action(action: String, type: String, id: Long, day: LocalDate? = null): PendingIntent = PendingIntent.getBroadcast(
        context, 0,
        Intent(action, ("nudge://$type/$id" + day?.let { "?${ReminderActionReceiver.DAY}=$it" }.orEmpty()).toUri(), context, ReminderActionReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun options(taskId: Long): PendingIntent = PendingIntent.getActivity(
        context, 0,
        Intent(Intent.ACTION_VIEW, "nudge://options/$taskId".toUri(), context, ReminderOptionsActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun fullScreen(taskId: Long): PendingIntent = PendingIntent.getActivity(
        context, 0,
        Intent(Intent.ACTION_VIEW, "nudge://alert/$taskId".toUri(), context, AlertActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        const val TASK = "task"
        const val HABIT = "habit"
        private const val SUMMARY = "summary"
        private const val GROUP = "com.nudge.app.REMINDERS"
        private const val RANK = "nudge.rank"
        private const val SHOWN_AT = "nudge.shownAt"
        private const val STAMP = "nudge.stamp"
        private const val MAX_LINES = 6
        const val MAX_VISIBLE = 20
        const val SETTLING_MILLIS = 120_000L
        private val LEAST_SUMMARY_TIME = Duration.ofHours(3)

        fun canUseFullScreen(context: Context): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
                context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
    }
}
