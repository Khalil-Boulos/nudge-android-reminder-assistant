package com.nudge.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

@Dao
interface TaskDao {

    // Undated tasks last; within a day, all-day tasks before timed ones.
    @Transaction
    @Query(
        """SELECT *, (SELECT COUNT(*) FROM task_notes WHERE taskId = tasks.id) AS noteCount FROM tasks
           WHERE status = 'ACTIVE' ORDER BY dueDate IS NULL, dueDate, dueTime IS NOT NULL, dueTime, id""",
    )
    fun observeActive(): Flow<List<TaskListRow>>

    @Transaction
    @Query("SELECT * FROM tasks WHERE id = :id")
    fun observeDetails(id: Long): Flow<TaskDetailsRow?>

    @Transaction
    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun details(id: Long): TaskDetailsRow?

    /** Everything that can still raise an alert. */
    @Query("SELECT * FROM tasks WHERE status = 'ACTIVE' AND dueDate IS NOT NULL")
    suspend fun scheduled(): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun find(id: Long): TaskEntity?

    /** Tasks in any state whose title, details, checklist or notes contain the text. */
    @Transaction
    @Query(
        """SELECT *, (SELECT COUNT(*) FROM task_notes WHERE taskId = tasks.id) AS noteCount FROM tasks
           WHERE title LIKE :pattern ESCAPE '\' OR description LIKE :pattern ESCAPE '\'
              OR id IN (SELECT taskId FROM subtasks WHERE title LIKE :pattern ESCAPE '\')
              OR id IN (SELECT taskId FROM task_notes WHERE text LIKE :pattern ESCAPE '\')
           ORDER BY status = 'ACTIVE' DESC, dueDate IS NULL, dueDate, dueTime, id""",
    )
    fun search(pattern: String): Flow<List<TaskListRow>>

    @Query("SELECT title, categoryId FROM tasks ORDER BY id DESC LIMIT :limit")
    suspend fun filedTitles(limit: Int): List<FiledTitleRow>

    @Insert suspend fun insert(task: TaskEntity): Long
    @Update suspend fun update(task: TaskEntity)
    @Query("DELETE FROM tasks WHERE id = :id") suspend fun delete(id: Long)
    @Query("UPDATE tasks SET categoryId = :to WHERE categoryId = :from") suspend fun moveCategory(from: Long, to: Long)

    // Checklist
    @Query("SELECT * FROM subtasks WHERE taskId = :taskId ORDER BY position, id") suspend fun subtasks(taskId: Long): List<SubtaskEntity>
    @Insert suspend fun insertSubtasks(subtasks: List<SubtaskEntity>)
    @Query("UPDATE subtasks SET isDone = :isDone WHERE id = :id") suspend fun setSubtaskDone(id: Long, isDone: Boolean)
    @Query("UPDATE subtasks SET isDone = 0 WHERE taskId = :taskId") suspend fun resetSubtasks(taskId: Long)
    @Query("DELETE FROM subtasks WHERE id = :id") suspend fun deleteSubtask(id: Long)
    @Query("DELETE FROM subtasks WHERE taskId = :taskId") suspend fun deleteSubtasksOf(taskId: Long)

    // Notes
    @Insert suspend fun insertNotes(notes: List<NoteEntity>)
    @Query("DELETE FROM task_notes WHERE id = :id") suspend fun deleteNote(id: Long)

    // History
    @Insert suspend fun insertLog(entries: List<LogEntity>): List<Long>
    @Query("DELETE FROM task_log WHERE id IN (:ids)") suspend fun deleteLog(ids: List<Long>)
    @Query("SELECT * FROM task_log WHERE id = :id") suspend fun logEntry(id: Long): LogEntity?

    /** Any entry that touches the period, by when it happened or by when it was due. */
    @Transaction
    @Query("SELECT * FROM task_log WHERE localDate BETWEEN :from AND :to OR slotDate BETWEEN :from AND :to ORDER BY at DESC, id DESC")
    fun observeLog(from: LocalDate, to: LocalDate): Flow<List<LoggedTaskRow>>

    @Transaction
    @Query("SELECT * FROM task_log WHERE outcome IN ('COMPLETED', 'SKIPPED') ORDER BY at DESC, id DESC LIMIT :limit")
    fun observeClosed(limit: Int): Flow<List<LoggedTaskRow>>
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY position, id") fun observe(): Flow<List<CategoryEntity>>
    @Query("SELECT * FROM categories ORDER BY position, id") suspend fun all(): List<CategoryEntity>
    @Insert suspend fun insert(category: CategoryEntity): Long
    @Update suspend fun update(category: CategoryEntity)
    @Query("DELETE FROM categories WHERE id = :id") suspend fun delete(id: Long)
}

@Dao
interface HabitDao {
    @Transaction @Query("SELECT * FROM habits ORDER BY isArchived, position, id") fun observe(): Flow<List<HabitRow>>
    @Transaction @Query("SELECT * FROM habits WHERE id = :id") fun observe(id: Long): Flow<HabitRow?>
    @Transaction @Query("SELECT * FROM habits WHERE id = :id") suspend fun find(id: Long): HabitRow?
    @Transaction @Query("SELECT * FROM habits WHERE isArchived = 0") suspend fun active(): List<HabitRow>
    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM habits") suspend fun nextPosition(): Int
    @Insert suspend fun insert(habit: HabitEntity): Long
    @Update suspend fun update(habit: HabitEntity)
    @Query("DELETE FROM habits WHERE id = :id") suspend fun delete(id: Long)
    @Upsert suspend fun upsertEntry(entry: HabitEntryEntity)
    @Query("DELETE FROM habit_entries WHERE habitId = :habitId AND date = :date") suspend fun deleteEntry(habitId: Long, date: LocalDate)
    @Insert suspend fun insertEntries(entries: List<HabitEntryEntity>)
}

/** Whole-table access for backup and restore. */
@Dao
interface BackupDao {
    @Query("SELECT * FROM categories") suspend fun categories(): List<CategoryEntity>
    @Query("SELECT * FROM tasks") suspend fun tasks(): List<TaskEntity>
    @Query("SELECT * FROM subtasks") suspend fun subtasks(): List<SubtaskEntity>
    @Query("SELECT * FROM task_notes") suspend fun notes(): List<NoteEntity>
    @Query("SELECT * FROM task_log") suspend fun log(): List<LogEntity>
    @Query("SELECT * FROM habits") suspend fun habits(): List<HabitEntity>
    @Query("SELECT * FROM habit_entries") suspend fun habitEntries(): List<HabitEntryEntity>

    @Query("DELETE FROM tasks") suspend fun clearTasks()
    @Query("DELETE FROM habits") suspend fun clearHabits()
    @Query("DELETE FROM categories") suspend fun clearCategories()
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertCategories(categories: List<CategoryEntity>)
}
