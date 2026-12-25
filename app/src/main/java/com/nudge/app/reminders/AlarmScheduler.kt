package com.nudge.app.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.nudge.app.MainActivity
import java.time.Instant

interface AlarmScheduler {
    /** Wakes the app at [at]. There is only ever one alarm; scheduling again replaces it. */
    fun schedule(at: Instant, isUrgent: Boolean)
    fun cancel()
}

/**
 * Keeps a single system alarm for the next thing that needs attention. The database is the source of
 * truth, so nothing can drift out of step with it, and the 500-alarms-per-app limit never applies.
 */
class SystemAlarmScheduler(private val context: Context) : AlarmScheduler {

    private val alarms = context.getSystemService(AlarmManager::class.java)

    /** Android 12 lets the user revoke this; from 13 on it is granted to reminder apps at install. */
    val canBeExact: Boolean
        get() = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()

    override fun schedule(at: Instant, isUrgent: Boolean) {
        val time = at.toEpochMilli()
        val operation = pendingIntent()
        if (canBeExact) {
            try {
                if (isUrgent) {
                    // An alarm-clock alarm is the only kind Doze never delays or throttles.
                    val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
                    alarms.setAlarmClock(AlarmManager.AlarmClockInfo(time, open), operation)
                } else {
                    alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, operation)
                }
                return
            } catch (_: SecurityException) {
                // Revoked between the check and the call. Late is still better than never.
            }
        }
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, operation)
    }

    override fun cancel() = alarms.cancel(pendingIntent())

    /** A second, independent alarm that lets the user see whether reminders get through on this phone. */
    fun scheduleTest(at: Instant) {
        val operation = PendingIntent.getBroadcast(
            context, 0, Intent(AlarmReceiver.TEST, null, context, AlarmReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (canBeExact) {
            try {
                return alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilli(), operation)
            } catch (_: SecurityException) {
                // Falls through to the kind of alarm a real reminder would get, too.
            }
        }
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilli(), operation)
    }

    private fun pendingIntent(): PendingIntent = PendingIntent.getBroadcast(
        context, 0, Intent(context, AlarmReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}
