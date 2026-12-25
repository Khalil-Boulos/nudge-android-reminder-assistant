package com.nudge.app.reminders

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.util.Log
import com.nudge.app.NudgeApp
import com.nudge.app.di.AppContainer
import com.nudge.app.work.WatchdogWorker
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Runs [work] to completion after `onReceive` has returned, keeping the CPU awake meanwhile. While the broadcast is
 * open, Android does not stop the app either. On a phone that is very busy, right after a restart for example, it is
 * handed back before the time is up, and the work goes on without it.
 */
private fun BroadcastReceiver.runAsync(context: Context, intent: Intent, work: suspend (AppContainer) -> Unit) {
    val container = (context.applicationContext as NudgeApp).container
    val result = goAsync()
    val time = if (intent.flags and Intent.FLAG_RECEIVER_FOREGROUND != 0) FOREGROUND_MILLIS else BACKGROUND_MILLIS
    val wakeLock = context.getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "nudge:reminder").apply { acquire(AWAKE_MILLIS) }
    container.scope.launch {
        val job = launch {
            try {
                work(container)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Nudge", "Reminder work failed", e)
            }
        }
        withTimeoutOrNull(time) { job.join() } ?: Log.w("Nudge", "Reminder work is taking long")
        result.finish()
        job.join()
        if (wakeLock.isHeld) wakeLock.release()
    }
}

/** Android allows ten seconds for a foreground broadcast and sixty for any other, which includes alarms. */
private const val FOREGROUND_MILLIS = 9_000L
private const val BACKGROUND_MILLIS = 50_000L
private const val AWAKE_MILLIS = 60_000L

/** The one alarm. Also works before the first unlock after a restart. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = (context.applicationContext as NudgeApp).container
        if (intent.action == TEST) {
            runAsync(context, intent) { it.notifier.showTest(it.settings.current()) }
        } else if (LockedReminders.isPhoneUnlocked(context)) {
            container.scheduleFallback()
            runAsync(context, intent) { it.engine.sync() }
        } else {
            container.checkWhileLocked()
        }
    }

    companion object {
        const val TEST = "com.nudge.app.action.TEST"
    }
}

/** Restarts, updates and clock changes: every event after which alarms are gone or point at the wrong time. */
class SystemEventReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = (context.applicationContext as NudgeApp).container
        when (intent.action) {
            Intent.ACTION_LOCKED_BOOT_COMPLETED -> if (!LockedReminders.isPhoneUnlocked(context)) container.checkWhileLocked()

            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                container.scheduleFallback()
                runAsync(context, intent) {
                    it.lockedReminders.clearNotice()
                    it.start()
                    it.engine.sync()
                    // Android clears an app's notifications when it updates it. On a busy phone that can happen after this.
                    if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) WatchdogWorker.lookAgain(context)
                }
            }

            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
            -> runAsync(context, intent) { it.engine.sync() }
        }
    }
}

/** The buttons on a notification, and swiping it away. */
class ReminderActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val type = intent.data?.host ?: return
        val id = intent.data?.lastPathSegment?.toLongOrNull() ?: return
        // At once, because this very swipe may have started the app, which then looks for missing reminders.
        if (intent.action == DISMISSED) (context.applicationContext as NudgeApp).container.engine.expectDismissals()
        runAsync(context, intent) { container ->
            when (type) {
                SystemNotifier.TASK -> when (intent.action) {
                    DONE -> container.taskActions.complete(id)
                    SNOOZE -> container.taskActions.snooze(id)
                    DISMISSED -> container.engine.dismissTask(id)
                }
                SystemNotifier.HABIT -> when (intent.action) {
                    DONE -> container.habitActions.checkIn(id, intent.data?.getQueryParameter(DAY)?.let(LocalDate::parse) ?: container.clock.today())
                    SNOOZE -> container.habitActions.snooze(id)
                    DISMISSED -> container.engine.dismissHabit(id)
                }
            }
        }
    }

    companion object {
        const val DONE = "com.nudge.app.action.DONE"
        const val SNOOZE = "com.nudge.app.action.SNOOZE"
        const val DISMISSED = "com.nudge.app.action.DISMISSED"

        /** The day an answer counts for. A habit reminder may be answered after midnight. */
        const val DAY = "day"
    }
}
