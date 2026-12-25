@file:UseSerializers(LocalTimeSerializer::class, LocalDateSerializer::class, InstantSerializer::class)

package com.nudge.app.data.backup

import com.nudge.app.domain.model.CategoryColor
import com.nudge.app.domain.model.MonthlyMode
import com.nudge.app.domain.model.Outcome
import com.nudge.app.domain.model.Priority
import com.nudge.app.domain.model.RepeatUnit
import com.nudge.app.domain.model.TaskStatus
import com.nudge.app.domain.model.VibrationStyle
import com.nudge.app.domain.settings.InstantSerializer
import com.nudge.app.domain.settings.LocalDateSerializer
import com.nudge.app.domain.settings.LocalTimeSerializer
import com.nudge.app.domain.settings.Settings
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import kotlinx.serialization.json.Json
import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/**
 * The backup file: plain, readable JSON. It is deliberately independent of the database schema, so a
 * backup made today can still be read after the tables change.
 */
@Serializable
data class BackupFile(
    val app: String,
    val format: Int,
    val createdAt: Instant,
    val settings: Settings? = null,
    val categories: List<CategoryRecord> = emptyList(),
    val tasks: List<TaskRecord> = emptyList(),
    val habits: List<HabitRecord> = emptyList(),
) {
    companion object {
        const val APP = "nudge"
        const val FORMAT = 1
    }
}

@Serializable
data class CategoryRecord(
    val id: Long,
    val name: String,
    val color: CategoryColor = CategoryColor.SLATE,
    val icon: String = "tag",
    val position: Int = 0,
    val builtIn: Boolean = false,
)

@Serializable
data class SlotRecord(val date: LocalDate, val time: LocalTime? = null)

@Serializable
data class RepeatRecord(
    val unit: RepeatUnit,
    val interval: Int = 1,
    val days: List<DayOfWeek> = emptyList(),
    val monthlyMode: MonthlyMode = MonthlyMode.DAY_OF_MONTH,
    val until: LocalDate? = null,
)

@Serializable
data class AlertRecord(
    val scheduledAt: Instant,
    val lastAlertAt: Instant? = null,
    val repeatCount: Int = 0,
    val snoozedUntil: Instant? = null,
    val isDismissed: Boolean = false,
)

@Serializable
data class TaskRecord(
    val title: String,
    val description: String = "",
    val categoryId: Long,
    val priority: Priority = Priority.MEDIUM,
    val startDate: LocalDate? = null,
    val times: List<LocalTime> = emptyList(),
    val repeat: RepeatRecord? = null,
    val slot: SlotRecord? = null,
    val due: SlotRecord? = null,
    val leadMinutes: List<Int> = emptyList(),
    val repeatMinutes: Int? = null,
    val sound: String? = null,
    val vibration: VibrationStyle? = null,
    val status: TaskStatus = TaskStatus.ACTIVE,
    val postponeCount: Int = 0,
    val createdAt: Instant,
    val updatedAt: Instant = createdAt,
    val closedAt: Instant? = null,
    val alert: AlertRecord,
    val checklist: List<ChecklistRecord> = emptyList(),
    val notes: List<NoteRecord> = emptyList(),
    val history: List<HistoryRecord> = emptyList(),
)

@Serializable
data class ChecklistRecord(val title: String, val done: Boolean = false)

@Serializable
data class NoteRecord(val text: String, val createdAt: Instant)

@Serializable
data class HistoryRecord(val slot: SlotRecord? = null, val outcome: Outcome, val at: Instant, val localDate: LocalDate)

@Serializable
enum class HabitScheduleKind { DAILY, ON_DAYS, TIMES_PER_WEEK, EVERY_N_DAYS }

@Serializable
data class HabitRecord(
    val name: String,
    val icon: String,
    val color: CategoryColor,
    val schedule: HabitScheduleKind = HabitScheduleKind.DAILY,
    val days: List<DayOfWeek> = emptyList(),
    val count: Int = 1,
    val target: Int = 1,
    val unit: String = "",
    val reminderTimes: List<LocalTime> = emptyList(),
    val startDate: LocalDate,
    val position: Int = 0,
    val archived: Boolean = false,
    val createdAt: Instant,
    val alert: AlertRecord,
    val remindedFor: LocalDate? = null,
    val entries: Map<String, Int> = emptyMap(),
)

/** Why a file cannot be restored, in words the user can act on. */
class BackupException(message: String, cause: Throwable? = null) : Exception(message, cause)

object BackupCodec {
    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    fun encode(file: BackupFile): String = json.encodeToString(BackupFile.serializer(), file)

    fun decode(text: String): BackupFile {
        val file = try {
            json.decodeFromString(BackupFile.serializer(), text)
        } catch (e: SerializationException) {
            throw BackupException("This file is not a Nudge backup, or it is damaged.", e)
        } catch (e: IllegalArgumentException) {
            throw BackupException("This backup contains values Nudge does not understand.", e)
        } catch (e: DateTimeException) {
            throw BackupException("This backup contains an invalid date or time.", e)
        }
        if (file.app != BackupFile.APP) throw BackupException("This file was not made by Nudge.")
        if (file.format > BackupFile.FORMAT) throw BackupException("This backup comes from a newer version of Nudge. Update the app first.")
        return file
    }
}
