package com.nudge.app.data.repository

import androidx.room.withTransaction
import com.nudge.app.data.db.HabitEntryEntity
import com.nudge.app.data.db.NudgeDatabase
import com.nudge.app.data.db.toEntity
import com.nudge.app.data.db.toModel
import com.nudge.app.domain.model.AlertState
import com.nudge.app.domain.model.Habit
import com.nudge.app.domain.model.HabitWithEntries
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate

class HabitRepository(private val db: NudgeDatabase) {
    private val dao = db.habits()

    val habits: Flow<List<HabitWithEntries>> = dao.observe().map { rows -> rows.map { it.toModel() } }

    fun habit(id: Long): Flow<HabitWithEntries?> = dao.observe(id).map { it?.toModel() }

    suspend fun find(id: Long): HabitWithEntries? = dao.find(id)?.toModel()

    suspend fun active(): List<HabitWithEntries> = dao.active().map { it.toModel() }

    suspend fun create(habit: Habit): Long = db.withTransaction {
        dao.insert(habit.copy(id = 0, position = dao.nextPosition()).toEntity())
    }

    /** Returns the habit as it is afterwards, or null if there is none. */
    suspend fun edit(id: Long, change: (Habit) -> Habit): HabitWithEntries? = db.withTransaction {
        val current = dao.find(id)?.toModel() ?: return@withTransaction null
        val updated = change(current.habit).copy(id = id)
        dao.update(updated.toEntity())
        current.copy(habit = updated)
    }

    suspend fun updateAlert(id: Long, change: (Habit) -> AlertState): HabitWithEntries? = edit(id) { it.copy(alert = change(it)) }

    /** Sets how often the habit was done on [date]; zero clears the day. */
    suspend fun setCount(id: Long, date: LocalDate, count: Int, alert: (Habit) -> AlertState = { it.alert }) = db.withTransaction {
        if (count <= 0) dao.deleteEntry(id, date) else dao.upsertEntry(HabitEntryEntity(id, date, count))
        updateAlert(id, alert)
    }

    suspend fun delete(id: Long): HabitWithEntries? = db.withTransaction {
        val habit = dao.find(id)?.toModel()
        dao.delete(id)
        habit
    }

    suspend fun restore(habit: HabitWithEntries) = db.withTransaction {
        dao.insert(habit.habit.toEntity())
        dao.insertEntries(habit.entries.map { it.toEntity() })
    }
}
