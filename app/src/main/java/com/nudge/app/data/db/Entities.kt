package com.nudge.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import com.nudge.app.domain.model.CategoryColor
import com.nudge.app.domain.model.MonthlyMode
import com.nudge.app.domain.model.Outcome
import com.nudge.app.domain.model.Priority
import com.nudge.app.domain.model.RepeatUnit
import com.nudge.app.domain.model.TaskStatus
import com.nudge.app.domain.model.VibrationStyle
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

@Entity(tableName = "categories", indices = [Index("name", unique = true)])
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long,
    @ColumnInfo(collate = ColumnInfo.NOCASE) val name: String,
    val color: CategoryColor,
    val icon: String,
    val position: Int,
    val isBuiltIn: Boolean,
)

@Entity(
    tableName = "tasks",
    foreignKeys = [
        ForeignKey(CategoryEntity::class, parentColumns = ["id"], childColumns = ["categoryId"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [Index("categoryId"), Index("status", "dueDate"), Index("nextAlertAt")],
)
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val title: String,
    val description: String,
    val categoryId: Long,
    val priority: Priority,

    // The schedule. No start date means the task has no date at all.
    val startDate: LocalDate?,
    val times: List<LocalTime>,
    val repeatUnit: RepeatUnit?,
    val repeatInterval: Int,
    val repeatDays: Set<DayOfWeek>,
    val monthlyMode: MonthlyMode,
    val repeatUntil: LocalDate?,

    // The current occurrence: its place in the schedule, and when it is due after any postponing.
    val slotDate: LocalDate?,
    val slotTime: LocalTime?,
    val dueDate: LocalDate?,
    val dueTime: LocalTime?,

    val leadMinutes: List<Int>,
    val repeatMinutes: Int?,
    val sound: String?,
    val vibration: VibrationStyle?,
    val status: TaskStatus,
    val postponeCount: Int,
    val createdAt: Instant,
    val updatedAt: Instant,
    val closedAt: Instant?,
    @Embedded val alert: AlertColumns,
)

data class AlertColumns(
    val scheduledAt: Instant,
    val lastAlertAt: Instant?,
    val repeatCount: Int,
    val snoozedUntil: Instant?,
    val nextAlertAt: Instant?,
    val isDismissed: Boolean,
)

@Entity(
    tableName = "subtasks",
    foreignKeys = [ForeignKey(TaskEntity::class, parentColumns = ["id"], childColumns = ["taskId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("taskId")],
)
data class SubtaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val taskId: Long,
    val title: String,
    val isDone: Boolean,
    val position: Int,
)

@Entity(
    tableName = "task_notes",
    foreignKeys = [ForeignKey(TaskEntity::class, parentColumns = ["id"], childColumns = ["taskId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("taskId")],
)
data class NoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val taskId: Long,
    val text: String,
    val createdAt: Instant,
)

@Entity(
    tableName = "task_log",
    foreignKeys = [ForeignKey(TaskEntity::class, parentColumns = ["id"], childColumns = ["taskId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("taskId"), Index("localDate"), Index("slotDate")],
)
data class LogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val taskId: Long,
    val slotDate: LocalDate?,
    val slotTime: LocalTime?,
    val outcome: Outcome,
    val at: Instant,
    val localDate: LocalDate,
)

enum class HabitScheduleType { DAILY, ON_DAYS, TIMES_PER_WEEK, EVERY_N_DAYS }

@Entity(tableName = "habits", indices = [Index("nextAlertAt")])
data class HabitEntity(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val name: String,
    val icon: String,
    val color: CategoryColor,
    val scheduleType: HabitScheduleType,
    val scheduleDays: Set<DayOfWeek>,
    /** Times per week, or the number of days between occurrences, depending on [scheduleType]. */
    val scheduleCount: Int,
    val target: Int,
    val unit: String,
    val reminderTimes: List<LocalTime>,
    val startDate: LocalDate,
    val position: Int,
    val isArchived: Boolean,
    val createdAt: Instant,
    @Embedded val alert: AlertColumns,
    val remindedFor: LocalDate?,
)

@Entity(
    tableName = "habit_entries",
    primaryKeys = ["habitId", "date"],
    foreignKeys = [ForeignKey(HabitEntity::class, parentColumns = ["id"], childColumns = ["habitId"], onDelete = ForeignKey.CASCADE)],
)
data class HabitEntryEntity(val habitId: Long, val date: LocalDate, val count: Int)

// ---- Query results ------------------------------------------------------------------------------------

data class TaskListRow(
    @Embedded val task: TaskEntity,
    val noteCount: Int,
    @Relation(parentColumn = "id", entityColumn = "taskId") val subtasks: List<SubtaskEntity>,
)

data class TaskDetailsRow(
    @Embedded val task: TaskEntity,
    @Relation(parentColumn = "id", entityColumn = "taskId") val subtasks: List<SubtaskEntity>,
    @Relation(parentColumn = "id", entityColumn = "taskId") val notes: List<NoteEntity>,
    @Relation(parentColumn = "id", entityColumn = "taskId") val log: List<LogEntity>,
)

data class LoggedTaskRow(
    @Embedded val entry: LogEntity,
    @Relation(parentColumn = "taskId", entityColumn = "id") val task: TaskEntity,
)

data class HabitRow(
    @Embedded val habit: HabitEntity,
    @Relation(parentColumn = "id", entityColumn = "habitId") val entries: List<HabitEntryEntity>,
)

data class FiledTitleRow(val title: String, val categoryId: Long)
