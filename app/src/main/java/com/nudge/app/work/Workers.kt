package com.nudge.app.work

import android.content.Context
import android.util.Log
import androidx.core.net.toUri
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.nudge.app.NudgeApp
import com.nudge.app.domain.settings.AutoBackup
import com.nudge.app.domain.settings.Settings
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Safety net behind the alarms. Some phones drop an app's alarms to save battery; once an hour this checks
 * whether anything slipped through, puts back reminders that got lost, and sets the next alarm again.
 */
class WatchdogWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {

    override suspend fun doWork(): Result {
        (applicationContext as NudgeApp).container.engine.sync()
        return Result.success()
    }

    companion object {
        private const val NAME = "watchdog"
        private const val EXTRA = "watchdog-extra"

        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                NAME, ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<WatchdogWorker>(1, TimeUnit.HOURS).build(),
            )
        }

        /** One extra check in two minutes. */
        fun lookAgain(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                EXTRA, ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<WatchdogWorker>().setInitialDelay(2, TimeUnit.MINUTES).build(),
            )
        }
    }
}

/** Writes a backup into the folder the user picked. */
class AutoBackupWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as NudgeApp).container
        val settings = container.settings.current()
        val folder = settings.autoBackupFolder
        if (settings.autoBackup == AutoBackup.OFF || folder == null) return Result.success()
        return try {
            container.backupFiles.writeAutomatic(folder.toUri())
            container.settings.update { it.copy(lastBackupAt = container.clock.now(), lastBackupFailed = false) }
            Result.success()
        } catch (e: IOException) {
            failed(e)
        } catch (e: SecurityException) {
            failed(e)
        }
    }

    /** The settings screen tells the user; the next regular run tries again. */
    private suspend fun failed(cause: Exception): Result {
        Log.w("Nudge", "Automatic backup failed", cause)
        if (runAttemptCount < 3) return Result.retry()
        (applicationContext as NudgeApp).container.settings.update { it.copy(lastBackupFailed = true) }
        return Result.failure()
    }

    companion object {
        private const val NAME = "auto-backup"

        fun apply(context: Context, settings: Settings) {
            val work = WorkManager.getInstance(context)
            val days = when (settings.autoBackup) {
                AutoBackup.OFF -> null
                AutoBackup.DAILY -> 1L
                AutoBackup.WEEKLY -> 7L
            }
            if (days == null || settings.autoBackupFolder == null) {
                work.cancelUniqueWork(NAME)
            } else {
                work.enqueueUniquePeriodicWork(
                    NAME, ExistingPeriodicWorkPolicy.UPDATE, PeriodicWorkRequestBuilder<AutoBackupWorker>(days, TimeUnit.DAYS).build(),
                )
            }
        }
    }
}
