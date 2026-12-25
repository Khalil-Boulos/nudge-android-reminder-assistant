package com.nudge.app.reminders

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.os.UserManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.nudge.app.MainActivity
import com.nudge.app.R
import java.time.Instant

/**
 * Covers the gap between a restart and the first unlock, for example after an overnight system update.
 * Until then Android keeps the database encrypted, so Nudge cannot know what is due, only when. It keeps
 * the upcoming alert times (nothing else) in storage that is readable while locked, and lets the user
 * know that something is waiting.
 */
class LockedReminders(private val context: Context, private val alarms: AlarmScheduler) {

    private val storage by lazy {
        context.createDeviceProtectedStorageContext().getSharedPreferences("locked_reminders", Context.MODE_PRIVATE)
    }

    fun remember(times: List<Instant>) = storage.edit {
        putString(KEY_TIMES, times.take(MAX_TIMES).joinToString(",") { it.toEpochMilli().toString() })
    }

    private fun times(): List<Instant> =
        storage.getString(KEY_TIMES, null).orEmpty().split(',').mapNotNull { it.toLongOrNull()?.let(Instant::ofEpochMilli) }

    /** Called on boot and on alarms while the phone is still locked for the first time. */
    fun check(now: Instant) {
        val (passed, ahead) = times().partition { it <= now }
        if (passed.isNotEmpty()) {
            notifyWaiting()
            remember(ahead)
        }
        ahead.minOrNull()?.let { alarms.schedule(it, isUrgent = false) }
    }

    /** The real reminders take over once the phone is unlocked. */
    fun clearNotice() = context.getSystemService(NotificationManager::class.java).cancel(TAG, 0)

    @SuppressLint("MissingPermission")
    private fun notifyWaiting() {
        val manager = context.getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(CHANNEL, "Before first unlock", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Tells you a reminder is waiting when the phone has restarted and is still locked"
            setSound(
                SoundCatalog.uri(context, BundledSound.NUDGE.choice),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build(),
            )
        }
        manager.createNotificationChannel(channel)
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        manager.notify(
            TAG, 0,
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(ContextCompat.getColor(context, R.color.brand))
                .setContentTitle("A reminder is waiting")
                .setContentText("Unlock your phone to see it")
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setContentIntent(open)
                .build(),
        )
    }

    companion object {
        private const val KEY_TIMES = "times"
        private const val MAX_TIMES = 60
        private const val CHANNEL = "locked"
        private const val TAG = "locked"

        fun isPhoneUnlocked(context: Context): Boolean = context.getSystemService(UserManager::class.java).isUserUnlocked
    }
}
