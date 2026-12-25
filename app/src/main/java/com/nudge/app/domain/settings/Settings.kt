@file:UseSerializers(LocalTimeSerializer::class, LocalDateSerializer::class, InstantSerializer::class)

package com.nudge.app.domain.settings

import com.nudge.app.domain.model.Priority
import com.nudge.app.domain.model.SoundChoice
import com.nudge.app.domain.model.VibrationStyle
import com.nudge.app.domain.reminder.AlertPolicy
import com.nudge.app.domain.reminder.QuietHours
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.WeekFields
import java.util.Locale

enum class ThemeMode { SYSTEM, LIGHT, DARK }

enum class WeekStart(val day: DayOfWeek?) {
    SYSTEM(null), MONDAY(DayOfWeek.MONDAY), SUNDAY(DayOfWeek.SUNDAY), SATURDAY(DayOfWeek.SATURDAY)
}

enum class AutoBackup { OFF, DAILY, WEEKLY }

/** Everything the user can configure. New fields need a default so older files and backups keep loading. */
@Serializable
data class Settings(
    val userName: String = "",
    val onboardingDone: Boolean = false,

    // Appearance
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val useWallpaperColors: Boolean = false,
    val weekStart: WeekStart = WeekStart.SYSTEM,

    // New reminders
    val defaultPriority: Priority = Priority.MEDIUM,
    val defaultCategoryId: Long? = null,
    val defaultLeadMinutes: List<Int> = emptyList(),
    val allDayTime: LocalTime = LocalTime.of(9, 0),
    val snoozeMinutes: Int = 10,

    // Follow-ups
    val repeatUntilDone: Boolean = true,
    val repeatMinutes: Map<Priority, Int> = AlertPolicy.DEFAULT_REPEAT_MINUTES,
    val allDayRepeatMinutes: Int = 180,
    val maxRepeats: Int = 0,
    val quietHoursEnabled: Boolean = true,
    val quietStart: LocalTime = LocalTime.of(22, 0),
    val quietEnd: LocalTime = LocalTime.of(7, 0),
    val urgentIgnoresQuietHours: Boolean = true,

    // Notifications
    val sounds: Map<Priority, String> = DEFAULT_SOUNDS,
    val vibrations: Map<Priority, VibrationStyle> = DEFAULT_VIBRATIONS,
    val habitSound: String = SoundChoice.BUNDLED_PREFIX + "glass",
    val habitVibration: VibrationStyle = VibrationStyle.SHORT,
    val fullScreenUrgent: Boolean = true,
    val ringUntilAnswered: Boolean = true,
    val morningBriefing: Boolean = true,
    val morningBriefingTime: LocalTime = LocalTime.of(8, 0),
    val eveningReview: Boolean = true,
    val eveningReviewTime: LocalTime = LocalTime.of(20, 30),

    // Privacy
    val hideOnLockScreen: Boolean = false,
    val appLock: Boolean = false,
    val blockScreenshots: Boolean = false,

    // Backup
    val autoBackup: AutoBackup = AutoBackup.OFF,
    val autoBackupFolder: String? = null,
    val lastBackupAt: Instant? = null,
    val lastBackupFailed: Boolean = false,

    // Bookkeeping
    val dismissedInsights: Set<String> = emptySet(),
    val lastBriefingDate: LocalDate? = null,
    val lastReviewDate: LocalDate? = null,
) {
    val alertPolicy: AlertPolicy
        get() = AlertPolicy(
            allDayTime = allDayTime,
            repeatUntilDone = repeatUntilDone,
            repeatMinutes = repeatMinutes,
            allDayRepeatMinutes = allDayRepeatMinutes,
            maxRepeats = maxRepeats,
            quietHours = if (quietHoursEnabled) QuietHours(quietStart, quietEnd) else null,
            urgentIgnoresQuietHours = urgentIgnoresQuietHours,
        )

    /** Follows the phone's region unless the user picked a day. */
    val firstDayOfWeek: DayOfWeek get() = weekStart.day ?: WeekFields.of(Locale.getDefault()).firstDayOfWeek

    /** Without the app's own notes to itself, to tell whether the *user* changed something. */
    fun withoutBookkeeping() = copy(
        lastBackupAt = null, lastBackupFailed = false,
        dismissedInsights = emptySet(), lastBriefingDate = null, lastReviewDate = null,
    )

    fun soundFor(priority: Priority): String = sounds[priority] ?: DEFAULT_SOUNDS.getValue(priority)
    fun vibrationFor(priority: Priority): VibrationStyle = vibrations[priority] ?: DEFAULT_VIBRATIONS.getValue(priority)
    fun repeatMinutesFor(priority: Priority): Int = repeatMinutes[priority] ?: AlertPolicy.DEFAULT_REPEAT_MINUTES.getValue(priority)

    companion object {
        val DEFAULT_SOUNDS = mapOf(
            Priority.LOW to SoundChoice.BUNDLED_PREFIX + "tap",
            Priority.MEDIUM to SoundChoice.BUNDLED_PREFIX + "nudge",
            Priority.HIGH to SoundChoice.BUNDLED_PREFIX + "marimba",
            Priority.URGENT to SoundChoice.BUNDLED_PREFIX + "beacon",
        )
        val DEFAULT_VIBRATIONS = mapOf(
            Priority.LOW to VibrationStyle.OFF,
            Priority.MEDIUM to VibrationStyle.SHORT,
            Priority.HIGH to VibrationStyle.DOUBLE,
            Priority.URGENT to VibrationStyle.INSISTENT,
        )
    }
}

object LocalTimeSerializer : KSerializer<LocalTime> {
    override val descriptor = PrimitiveSerialDescriptor("LocalTime", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: LocalTime) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): LocalTime = LocalTime.parse(decoder.decodeString())
}

object LocalDateSerializer : KSerializer<LocalDate> {
    override val descriptor = PrimitiveSerialDescriptor("LocalDate", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: LocalDate) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): LocalDate = LocalDate.parse(decoder.decodeString())
}

object InstantSerializer : KSerializer<Instant> {
    override val descriptor = PrimitiveSerialDescriptor("Instant", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: Instant) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): Instant = Instant.parse(decoder.decodeString())
}
