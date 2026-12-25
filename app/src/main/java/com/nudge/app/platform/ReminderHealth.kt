package com.nudge.app.platform

import android.annotation.SuppressLint
import android.app.Activity
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.net.toUri
import com.nudge.app.reminders.NotificationChannels
import com.nudge.app.reminders.SystemAlarmScheduler
import com.nudge.app.reminders.SystemNotifier

/** Everything outside the app's control that can keep a reminder from getting through. */
data class ReminderHealth(
    val notificationsAllowed: Boolean,
    val exactAlarmsAllowed: Boolean,
    val fullScreenAllowed: Boolean,
    val unrestrictedBattery: Boolean,
    val blockedChannels: List<String>,
) {
    /** Reminders would be missed or late. Battery and full-screen are worth improving but not critical. */
    val hasProblem: Boolean get() = !notificationsAllowed || !exactAlarmsAllowed || blockedChannels.isNotEmpty()

    companion object {
        fun check(context: Context) = ReminderHealth(
            notificationsAllowed = context.getSystemService(NotificationManager::class.java).areNotificationsEnabled(),
            exactAlarmsAllowed = SystemAlarmScheduler(context).canBeExact,
            fullScreenAllowed = SystemNotifier.canUseFullScreen(context),
            unrestrictedBattery = context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName),
            blockedChannels = NotificationChannels(context).blocked(),
        )
    }
}

/** Shortcuts into the system settings that matter for reminders. */
object SystemScreens {

    fun notifications(context: Context) = open(
        context,
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
    )

    fun exactAlarms(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            open(context, Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, packageUri(context)))
        } else {
            appInfo(context)
        }
    }

    fun fullScreen(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            open(context, Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, packageUri(context)))
        } else {
            notifications(context)
        }
    }

    @SuppressLint("BatteryLife") // A reminder app that is put to sleep is the case this exemption exists for.
    fun battery(context: Context) = open(context, Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri(context)))

    fun appInfo(context: Context) = open(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri(context)))

    private fun packageUri(context: Context) = "package:${context.packageName}".toUri()

    /** Some manufacturers leave individual settings screens out; the app's own page always exists. */
    private fun open(context: Context, intent: Intent) {
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            if (intent.action != Settings.ACTION_APPLICATION_DETAILS_SETTINGS) appInfo(context)
        }
    }
}
