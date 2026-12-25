package com.nudge.app.di

import android.content.Context
import android.util.Log
import com.nudge.app.data.backup.BackupFiles
import com.nudge.app.data.backup.BackupRepository
import com.nudge.app.data.db.NudgeDatabase
import com.nudge.app.data.repository.CategoryRepository
import com.nudge.app.data.repository.HabitRepository
import com.nudge.app.data.repository.TaskRepository
import com.nudge.app.data.settings.SettingsRepository
import com.nudge.app.domain.AppClock
import com.nudge.app.platform.deviceFormats
import com.nudge.app.reminders.BriefingWriter
import com.nudge.app.reminders.HabitActions
import com.nudge.app.reminders.LockedReminders
import com.nudge.app.reminders.NotificationChannels
import com.nudge.app.reminders.ReminderEngine
import com.nudge.app.reminders.ReminderNotifier
import com.nudge.app.reminders.SystemAlarmScheduler
import com.nudge.app.reminders.SystemNotifier
import com.nudge.app.reminders.TaskActions
import com.nudge.app.ui.common.Messages
import com.nudge.app.work.AutoBackupWorker
import com.nudge.app.work.WatchdogWorker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Creates and connects the app's long-lived objects. Everything is lazy on purpose: until the phone has
 * been unlocked for the first time after a restart, the database and settings are still encrypted and
 * merely touching them would crash.
 */
class AppContainer(private val context: Context, val clock: AppClock = AppClock.System) {

    /** Outlives every screen, so work the user started is finished even when they leave right away. */
    val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e -> Log.e("Nudge", "Background work failed", e) },
    )

    private val database by lazy { NudgeDatabase.create(context) }
    val settings by lazy { SettingsRepository.create(context, CoroutineScope(SupervisorJob() + Dispatchers.IO)) }
    val tasks by lazy { TaskRepository(database) }
    val habits by lazy { HabitRepository(database) }
    val categories by lazy { CategoryRepository(database) }
    val backups by lazy { BackupRepository(database, settings, clock) }
    val backupFiles by lazy { BackupFiles(context, backups, clock) }

    val channels by lazy { NotificationChannels(context) }
    val notifier: ReminderNotifier by lazy { SystemNotifier(context, channels, clock) { deviceFormats(context) } }
    private val alarms by lazy { SystemAlarmScheduler(context) }
    val lockedReminders by lazy { LockedReminders(context, alarms) }

    /** Confirmations that may outlive the screen that caused them. */
    val messages = Messages()
    val engine by lazy {
        ReminderEngine(
            tasks, habits, categories, settings, alarms, notifier, lockedReminders, clock,
            BriefingWriter(clock) { deviceFormats(context) },
        )
    }
    /** Dates and times in words, for text that is written outside a screen. */
    suspend fun formats() = deviceFormats(context, settings.current().firstDayOfWeek)

    val taskActions by lazy { TaskActions(tasks, settings, engine, notifier, clock) }
    val habitActions by lazy { HabitActions(habits, settings, engine, notifier, clock) }

    private val isStarted = AtomicBoolean(false)

    /** Brings everything up to date and keeps following settings changes. Needs an unlocked phone. */
    fun start() {
        if (!isStarted.compareAndSet(false, true)) return
        scope.launch {
            settings.settings.map { it.withoutBookkeeping() }.distinctUntilChanged().collect { current ->
                attempt("update the notification channels") {
                    channels.refresh(current, tasks.activeTasks.first().map { it.task }.filter { it.sound != null || it.vibration != null })
                }
                attempt("bring the reminders up to date") { engine.sync() }
                attempt("plan the automatic backup") { AutoBackupWorker.apply(context, current) }
            }
        }
        scope.launch { WatchdogWorker.schedule(context) }
    }

    /** These steps do not depend on each other, so a problem in one is no reason to skip the rest. */
    private suspend fun attempt(what: String, step: suspend () -> Unit) = try {
        step()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e("Nudge", "Could not $what", e)
        Unit
    }

    fun checkWhileLocked() = lockedReminders.check(clock.now())

    /**
     * For moments without a pending alarm: when it has just gone off, and after a restart or an update. Should Android stop
     * the app before the engine has set the next one, this brings it back. Normally it is replaced right away.
     */
    fun scheduleFallback() = alarms.schedule(clock.now().plus(ReminderEngine.RETRY_AFTER), isUrgent = false)

    /** Leaves enough time to lock the phone first. */
    fun sendTestReminder() = alarms.scheduleTest(clock.now().plusSeconds(TEST_DELAY_SECONDS))

    companion object {
        const val TEST_DELAY_SECONDS = 10L
    }
}
