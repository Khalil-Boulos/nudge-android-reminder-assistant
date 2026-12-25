package com.nudge.app.data.repository

import android.database.sqlite.SQLiteConstraintException
import androidx.room.withTransaction
import com.nudge.app.data.db.NudgeDatabase
import com.nudge.app.data.db.toEntity
import com.nudge.app.data.db.toModel
import com.nudge.app.domain.model.Category
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class CategoryRepository(private val db: NudgeDatabase) {
    private val dao = db.categories()

    val categories: Flow<List<Category>> = dao.observe().map { rows -> rows.map { it.toModel() } }

    suspend fun all(): List<Category> = dao.all().map { it.toModel() }

    /** Returns false when another category already has that name. */
    suspend fun save(category: Category): Boolean = try {
        db.withTransaction {
            if (category.id == 0L) {
                val position = (dao.all().maxOfOrNull { it.position } ?: -1) + 1
                dao.insert(category.copy(position = position).toEntity())
            } else {
                dao.update(category.toEntity())
            }
        }
        true
    } catch (_: SQLiteConstraintException) {
        false
    }

    /** Deletes a category; its tasks move to "Other" (or whichever category is left). */
    suspend fun delete(id: Long) = db.withTransaction {
        val others = dao.all().filter { it.id != id }
        val fallback = others.firstOrNull { it.name.equals("Other", ignoreCase = true) } ?: others.lastOrNull() ?: return@withTransaction
        db.tasks().moveCategory(id, fallback.id)
        dao.delete(id)
    }
}
