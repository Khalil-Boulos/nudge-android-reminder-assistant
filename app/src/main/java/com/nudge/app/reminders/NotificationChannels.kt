package com.nudge.app.reminders

import android.app.NotificationChannel
import android.app.NotificationChannelGroup
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import com.nudge.app.domain.model.Priority
import com.nudge.app.domain.model.Task
import com.nudge.app.domain.model.VibrationStyle
import com.nudge.app.domain.settings.Settings

/**
 * Android fixes a channel's sound and vibration when it is created. To let the user change them inside
 * the app, each combination gets its own channel (the id is derived from the settings) and channels
 * nobody uses any more are removed. The same settings always lead back to the same channel, so anything
 * the user adjusts in Android's own notification settings sticks.
 */
class NotificationChannels(private val context: Context) {

    private val manager = context.getSystemService(NotificationManager::class.java)

    fun forTask(priority: Priority, sound: String, vibration: VibrationStyle, isCustom: Boolean): String {
        val id = taskChannelId(priority, sound, vibration)
        val name = "${label(priority)} priority" + if (isCustom) " (custom)" else ""
        val importance = if (priority == Priority.LOW) NotificationManager.IMPORTANCE_DEFAULT else NotificationManager.IMPORTANCE_HIGH
        return create(id, name, GROUP_REMINDERS, importance, sound, vibration, asAlarm = priority == Priority.URGENT)
    }

    fun forHabits(settings: Settings): String = create(
        "habit.${fingerprint(settings.habitSound, settings.habitVibration)}", "Habit reminders", GROUP_HABITS,
        NotificationManager.IMPORTANCE_HIGH, settings.habitSound, settings.habitVibration,
    )

    fun forBriefings(): String = create(
        "briefing", "Morning briefing and evening check-in", GROUP_ASSISTANT,
        NotificationManager.IMPORTANCE_DEFAULT, BundledSound.DAWN.choice, VibrationStyle.OFF,
    )

    private fun create(
        id: String, name: String, group: String, importance: Int, sound: String, vibration: VibrationStyle, asAlarm: Boolean = false,
    ): String {
        ensureGroups()
        val channel = NotificationChannel(id, name, importance).apply {
            this.group = group
            val attributes = AudioAttributes.Builder()
                .setUsage(if (asAlarm) AudioAttributes.USAGE_ALARM else AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
            setSound(SoundCatalog.uri(context, sound), attributes)
            enableVibration(vibration != VibrationStyle.OFF)
            VibrationPatterns.of(vibration)?.let { vibrationPattern = it }
            enableLights(true)
            setShowBadge(true)
        }
        manager.createNotificationChannel(channel)
        return id
    }

    /** Creates the channels for the current settings up front, so they show in Android's settings, and drops stale ones. */
    fun refresh(settings: Settings, tasksWithOwnSound: List<Task> = emptyList()) {
        val current = Priority.entries.map { forTask(it, settings.soundFor(it), settings.vibrationFor(it), isCustom = false) } +
            forHabits(settings) + forBriefings() +
            tasksWithOwnSound.map { task ->
                taskChannelId(task.priority, task.sound ?: settings.soundFor(task.priority), task.vibration ?: settings.vibrationFor(task.priority))
            }
        // Deleting a channel takes its notifications with it, so one that is still showing a reminder has to wait.
        val showing = manager.activeNotifications.map { it.notification.channelId }
        manager.notificationChannels
            .filter { (it.id.startsWith("task.") || it.id.startsWith("habit.")) && it.id !in current && it.id !in showing }
            .forEach { manager.deleteNotificationChannel(it.id) }
    }

    private fun taskChannelId(priority: Priority, sound: String, vibration: VibrationStyle) =
        "task.${priority.name.lowercase()}.${fingerprint(sound, vibration)}"

    /** Names of channels the user has switched off in Android's settings. */
    fun blocked(): List<String> = manager.notificationChannels
        .filter { it.importance == NotificationManager.IMPORTANCE_NONE }.map { it.name.toString() }

    private fun ensureGroups() = manager.createNotificationChannelGroups(
        listOf(
            NotificationChannelGroup(GROUP_REMINDERS, "Reminders"),
            NotificationChannelGroup(GROUP_HABITS, "Habits"),
            NotificationChannelGroup(GROUP_ASSISTANT, "Assistant"),
        ),
    )

    private fun fingerprint(sound: String, vibration: VibrationStyle): String = Integer.toHexString("$sound|$vibration".hashCode())

    private companion object {
        const val GROUP_REMINDERS = "reminders"
        const val GROUP_HABITS = "habits"
        const val GROUP_ASSISTANT = "assistant"

        fun label(priority: Priority) = priority.name.lowercase().replaceFirstChar(Char::uppercase)
    }
}

object VibrationPatterns {
    /** Alternating pause and buzz, in milliseconds. */
    fun of(style: VibrationStyle): LongArray? = when (style) {
        VibrationStyle.OFF -> null
        VibrationStyle.SHORT -> longArrayOf(0, 180)
        VibrationStyle.DOUBLE -> longArrayOf(0, 140, 120, 140)
        VibrationStyle.LONG -> longArrayOf(0, 650)
        VibrationStyle.INSISTENT -> longArrayOf(0, 400, 180, 400, 180, 800)
    }
}
