package com.nudge.app.data.repository

import androidx.room.withTransaction
import com.nudge.app.data.db.NudgeDatabase
import com.nudge.app.data.db.toEntity
import com.nudge.app.data.db.toModel
import com.nudge.app.domain.capture.CategorySuggester
import com.nudge.app.domain.model.AlertState
import com.nudge.app.domain.model.LoggedTask
import com.nudge.app.domain.model.Subtask
import com.nudge.app.domain.model.Task
import com.nudge.app.domain.model.TaskDetails
import com.nudge.app.domain.model.TaskNote
import com.nudge.app.domain.model.TaskWithSubtasks
import com.nudge.app.domain.task.TaskChange
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate

/** What it takes to undo a [TaskChange] after the fact. */
data class AppliedChange(val before: Task, val after: Task, val subtasksBefore: List<Subtask>, val logIds: List<Long>)

/**
 * Tasks and everything attached to them. Every mutation reads, changes and writes inside one transaction,
 * so the reminder engine and the UI can never overwrite each other's work.
 */
class TaskRepository(private val db: NudgeDatabase) {
    private val dao = db.tasks()

    val activeTasks: Flow<List<TaskWithSubtasks>> = dao.observeActive().map { rows -> rows.map { it.toModel() } }

    fun details(id: Long): Flow<TaskDetails?> = dao.observeDetails(id).map { it?.toModel() }

    fun log(from: LocalDate, to: LocalDate): Flow<List<LoggedTask>> = dao.observeLog(from, to).map { rows -> rows.map { it.toModel() } }

    /** Finished and skipped occurrences, most recent first. */
    fun closed(limit: Int): Flow<List<LoggedTask>> = dao.observeClosed(limit).map { rows -> rows.map { it.toModel() } }

    fun search(text: String): Flow<List<TaskWithSubtasks>> {
        val escaped = text.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
        return dao.search("%$escaped%").map { rows -> rows.map { it.toModel() } }
    }

    suspend fun find(id: Long): Task? = dao.find(id)?.toModel()

    suspend fun findDetails(id: Long): TaskDetails? = dao.details(id)?.toModel()

    suspend fun scheduled(): List<Task> = dao.scheduled().map { it.toModel() }

    suspend fun filedTitles(limit: Int = 500): List<CategorySuggester.FiledTitle> =
        dao.filedTitles(limit).map { CategorySuggester.FiledTitle(it.title, it.categoryId) }

    suspend fun create(task: Task, checklist: List<Subtask> = emptyList()): Long = db.withTransaction {
        val id = dao.insert(task.copy(id = 0).toEntity())
        replaceSubtasks(id, checklist)
        id
    }

    /** Saves edits. [change] receives the current state, which may be newer than what the editor loaded. */
    suspend fun edit(id: Long, checklist: List<Subtask>? = null, change: (Task) -> Task) = db.withTransaction {
        val current = dao.find(id)?.toModel() ?: return@withTransaction
        dao.update(change(current).copy(id = id).toEntity())
        if (checklist != null) replaceSubtasks(id, checklist)
    }

    private suspend fun replaceSubtasks(taskId: Long, checklist: List<Subtask>) {
        dao.deleteSubtasksOf(taskId)
        dao.insertSubtasks(checklist.mapIndexed { i, item -> item.copy(id = 0, taskId = taskId, position = i).toEntity() })
    }

    /** Runs a lifecycle change. Returns what is needed to undo it, or `null` if there was nothing to do. */
    suspend fun change(id: Long, block: (Task) -> TaskChange?): AppliedChange? = db.withTransaction {
        val before = dao.find(id)?.toModel() ?: return@withTransaction null
        val change = block(before) ?: return@withTransaction null
        val subtasks = dao.subtasks(id).map { it.toModel() }
        dao.update(change.task.toEntity())
        val logIds = dao.insertLog(change.log.map { it.toEntity() })
        if (change.resetChecklist) dao.resetSubtasks(id)
        AppliedChange(before, change.task, subtasks, logIds)
    }

    suspend fun revert(change: AppliedChange) = db.withTransaction {
        if (dao.find(change.before.id) == null) return@withTransaction
        dao.update(change.before.toEntity())
        change.subtasksBefore.forEach { dao.setSubtaskDone(it.id, it.isDone) }
        dao.deleteLog(change.logIds)
    }

    suspend fun updateAlert(id: Long, change: (Task) -> AlertState): Task? = db.withTransaction {
        val current = dao.find(id)?.toModel() ?: return@withTransaction null
        val updated = current.copy(alert = change(current))
        if (updated != current) dao.update(updated.toEntity())
        updated
    }

    suspend fun removeLogEntry(id: Long) = dao.deleteLog(listOf(id))

    /** Deletes the task and hands back everything it contained, so the deletion can be undone. */
    suspend fun delete(id: Long): TaskDetails? = db.withTransaction {
        val details = dao.details(id)?.toModel()
        dao.delete(id)
        details
    }

    suspend fun restore(details: TaskDetails) = db.withTransaction {
        dao.insert(details.task.toEntity())
        dao.insertSubtasks(details.subtasks.map { it.toEntity() })
        dao.insertNotes(details.notes.map { it.toEntity() })
        dao.insertLog(details.log.map { it.toEntity() })
        Unit
    }

    suspend fun setSubtaskDone(id: Long, isDone: Boolean) = dao.setSubtaskDone(id, isDone)

    suspend fun addSubtask(taskId: Long, title: String) = db.withTransaction {
        val position = (dao.subtasks(taskId).maxOfOrNull { it.position } ?: -1) + 1
        dao.insertSubtasks(listOf(Subtask(taskId = taskId, title = title, position = position).toEntity()))
    }

    suspend fun deleteSubtask(id: Long) = dao.deleteSubtask(id)

    suspend fun addNote(taskId: Long, text: String, now: Instant) =
        dao.insertNotes(listOf(TaskNote(taskId = taskId, text = text, createdAt = now).toEntity()))

    suspend fun deleteNote(id: Long) = dao.deleteNote(id)
}
