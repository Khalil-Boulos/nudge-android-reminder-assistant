package com.nudge.app.data.backup

import androidx.room.withTransaction
import com.nudge.app.data.db.NudgeDatabase
import com.nudge.app.data.db.toEntity
import com.nudge.app.data.db.toModel
import com.nudge.app.data.settings.SettingsRepository
import com.nudge.app.domain.AppClock
import com.nudge.app.domain.model.AlertState
import com.nudge.app.domain.model.Category
import com.nudge.app.domain.model.Habit
import com.nudge.app.domain.model.HabitEntry
import com.nudge.app.domain.model.HabitSchedule
import com.nudge.app.domain.model.LogEntry
import com.nudge.app.domain.model.Recurrence
import com.nudge.app.domain.model.Schedule
import com.nudge.app.domain.model.Slot
import com.nudge.app.domain.model.Subtask
import com.nudge.app.domain.model.Task
import com.nudge.app.domain.model.TaskNote
import java.time.DateTimeException
import java.time.LocalDate

enum class RestoreMode {
    /** Start over with exactly what the backup contains. */
    REPLACE,

    /** Keep what is here and add whatever the backup has on top. */
    MERGE,
}

data class RestoreResult(val tasks: Int, val habits: Int, internal val categoryIds: Map<Long, Long> = emptyMap())

class BackupRepository(
    private val db: NudgeDatabase,
    private val settings: SettingsRepository,
    private val clock: AppClock,
) {
    suspend fun export(): BackupFile = db.withTransaction {
        val dao = db.backup()
        val subtasks = dao.subtasks().groupBy { it.taskId }
        val notes = dao.notes().groupBy { it.taskId }
        val log = dao.log().groupBy { it.taskId }
        val entries = dao.habitEntries().groupBy { it.habitId }
        BackupFile(
            app = BackupFile.APP,
            format = BackupFile.FORMAT,
            createdAt = clock.now(),
            settings = settings.current(),
            categories = dao.categories().map { CategoryRecord(it.id, it.name, it.color, it.icon, it.position, it.isBuiltIn) },
            tasks = dao.tasks().map { row ->
                row.toModel().toRecord(
                    checklist = subtasks[row.id].orEmpty().sortedBy { it.position }.map { ChecklistRecord(it.title, it.isDone) },
                    notes = notes[row.id].orEmpty().map { NoteRecord(it.text, it.createdAt) },
                    history = log[row.id].orEmpty().map { it.toModel() }
                        .map { HistoryRecord(it.slot?.toRecord(), it.outcome, it.at, it.localDate) },
                )
            },
            habits = dao.habits().map { row -> row.toModel().toRecord(entries[row.id].orEmpty().associate { it.date.toString() to it.count }) },
        )
    }

    /** All or nothing: if anything in the file is unusable, the existing data stays exactly as it was. */
    suspend fun restore(file: BackupFile, mode: RestoreMode): RestoreResult {
        val result = try {
            db.withTransaction { write(file, mode) }
        } catch (e: IllegalArgumentException) {
            throw BackupException("This backup contains values Nudge does not understand.", e)
        } catch (e: DateTimeException) {
            throw BackupException("This backup contains an invalid date or time.", e)
        }
        val restored = file.settings
        if (mode == RestoreMode.REPLACE && restored != null) {
            settings.update { current ->
                restored.copy(
                    onboardingDone = true,
                    // Rows get new ids when they are restored, so anything that refers to one has to follow.
                    defaultCategoryId = restored.defaultCategoryId?.let { result.categoryIds[it] },
                    dismissedInsights = emptySet(),
                    // Tied to this phone: a folder permission or a screen lock does not travel with a file.
                    autoBackup = current.autoBackup,
                    autoBackupFolder = current.autoBackupFolder,
                    lastBackupAt = current.lastBackupAt,
                    lastBackupFailed = current.lastBackupFailed,
                    appLock = current.appLock,
                )
            }
        }
        return result
    }

    private suspend fun write(file: BackupFile, mode: RestoreMode): RestoreResult {
        if (mode == RestoreMode.REPLACE) {
            db.backup().clearTasks()
            db.backup().clearHabits()
            db.backup().clearCategories()
        }
        val categoryIds = writeCategories(file.categories)
        val fallback = categoryIds.values.firstOrNull() ?: ensureAnyCategory()

        val tasks = db.tasks()
        val known = if (mode == RestoreMode.MERGE) db.backup().tasks().map { it.title to it.createdAt }.toSet() else emptySet()
        val newTasks = file.tasks.filter { (it.title to it.createdAt) !in known }
        for (record in newTasks) {
            val id = tasks.insert(record.toModel(categoryIds[record.categoryId] ?: fallback).toEntity())
            tasks.insertSubtasks(record.checklist.mapIndexed { i, item -> Subtask(0, id, item.title, item.done, i).toEntity() })
            tasks.insertNotes(record.notes.map { TaskNote(0, id, it.text, it.createdAt).toEntity() })
            tasks.insertLog(record.history.map { LogEntry(0, id, it.slot?.toModel(), it.outcome, it.at, it.localDate).toEntity() })
        }

        val habits = db.habits()
        val knownHabits = if (mode == RestoreMode.MERGE) db.backup().habits().map { it.name to it.createdAt }.toSet() else emptySet()
        val newHabits = file.habits.filter { (it.name to it.createdAt) !in knownHabits }
        for (record in newHabits) {
            val id = habits.insert(record.toModel().toEntity())
            habits.insertEntries(record.entries.map { (date, count) -> HabitEntry(id, LocalDate.parse(date), count).toEntity() })
        }
        return RestoreResult(newTasks.size, newHabits.size, categoryIds)
    }

    /** Matches categories by name, so merging never produces a second "Work". Returns old id -> new id. */
    private suspend fun writeCategories(records: List<CategoryRecord>): Map<Long, Long> {
        val dao = db.categories()
        return records.associate { record ->
            val existing = dao.all().firstOrNull { it.name.equals(record.name, ignoreCase = true) }
            val id = existing?.id ?: dao.insert(Category(0, record.name, record.color, record.icon, record.position, record.builtIn).toEntity())
            record.id to id
        }
    }

    private suspend fun ensureAnyCategory(): Long {
        db.categories().all().firstOrNull()?.let { return it.id }
        db.backup().insertCategories(NudgeDatabase.DEFAULT_CATEGORIES)
        return NudgeDatabase.DEFAULT_CATEGORIES.last().id
    }

    suspend fun deleteEverything() {
        db.withTransaction {
            db.backup().clearTasks()
            db.backup().clearHabits()
            db.backup().clearCategories()
            db.backup().insertCategories(NudgeDatabase.DEFAULT_CATEGORIES)
        }
    }

    // ---- Records ----------------------------------------------------------------------------------------

    private fun Slot.toRecord() = SlotRecord(date, time)
    private fun SlotRecord.toModel() = Slot(date, time)
    private fun AlertState.toRecord() = AlertRecord(scheduledAt, lastAlertAt, repeatCount, snoozedUntil, isDismissed)
    private fun AlertRecord.toModel() = AlertState(scheduledAt, lastAlertAt, repeatCount, snoozedUntil, isDismissed = isDismissed)

    private fun Task.toRecord(checklist: List<ChecklistRecord>, notes: List<NoteRecord>, history: List<HistoryRecord>) = TaskRecord(
        title = title, description = description, categoryId = categoryId, priority = priority,
        startDate = schedule?.startDate, times = schedule?.times.orEmpty(),
        repeat = schedule?.recurrence?.let { RepeatRecord(it.unit, it.interval, it.daysOfWeek.sorted(), it.monthlyMode, it.until) },
        slot = slot?.toRecord(), due = due?.toRecord(), leadMinutes = leadMinutes, repeatMinutes = repeatMinutes,
        sound = sound, vibration = vibration, status = status, postponeCount = postponeCount,
        createdAt = createdAt, updatedAt = updatedAt, closedAt = closedAt, alert = alert.toRecord(),
        checklist = checklist, notes = notes, history = history,
    )

    private fun TaskRecord.toModel(category: Long) = Task(
        title = title, description = description, categoryId = category, priority = priority,
        schedule = startDate?.let { start ->
            Schedule(start, times, repeat?.let { Recurrence(it.unit, it.interval, it.days.toSet(), it.monthlyMode, it.until) })
        },
        slot = slot?.toModel(), due = due?.toModel(), leadMinutes = leadMinutes, repeatMinutes = repeatMinutes,
        sound = sound, vibration = vibration, status = status, postponeCount = postponeCount,
        createdAt = createdAt, updatedAt = updatedAt, closedAt = closedAt, alert = alert.toModel(),
    )

    private fun Habit.toRecord(entries: Map<String, Int>): HabitRecord {
        val schedule = schedule
        return HabitRecord(
            name = name, icon = icon, color = color,
            schedule = when (schedule) {
                HabitSchedule.Daily -> HabitScheduleKind.DAILY
                is HabitSchedule.OnDays -> HabitScheduleKind.ON_DAYS
                is HabitSchedule.TimesPerWeek -> HabitScheduleKind.TIMES_PER_WEEK
                is HabitSchedule.EveryNDays -> HabitScheduleKind.EVERY_N_DAYS
            },
            days = (schedule as? HabitSchedule.OnDays)?.days.orEmpty().sorted(),
            count = (schedule as? HabitSchedule.TimesPerWeek)?.times ?: (schedule as? HabitSchedule.EveryNDays)?.interval ?: 1,
            target = target, unit = unit, reminderTimes = reminderTimes, startDate = startDate, position = position,
            archived = isArchived, createdAt = createdAt, alert = alert.toRecord(), remindedFor = remindedFor, entries = entries,
        )
    }

    private fun HabitRecord.toModel() = Habit(
        name = name, icon = icon, color = color,
        schedule = when (schedule) {
            HabitScheduleKind.DAILY -> HabitSchedule.Daily
            HabitScheduleKind.ON_DAYS -> HabitSchedule.OnDays(days.toSet())
            HabitScheduleKind.TIMES_PER_WEEK -> HabitSchedule.TimesPerWeek(count)
            HabitScheduleKind.EVERY_N_DAYS -> HabitSchedule.EveryNDays(count)
        },
        target = target.coerceAtLeast(1), unit = unit, reminderTimes = reminderTimes, startDate = startDate, position = position,
        isArchived = archived, createdAt = createdAt, alert = alert.toModel(), remindedFor = remindedFor,
    )
}
