package com.nudge.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.sqlite.db.SupportSQLiteDatabase
import com.nudge.app.domain.model.CategoryColor

@Database(
    entities = [
        CategoryEntity::class, TaskEntity::class, SubtaskEntity::class, NoteEntity::class, LogEntity::class,
        HabitEntity::class, HabitEntryEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class NudgeDatabase : RoomDatabase() {
    abstract fun tasks(): TaskDao
    abstract fun categories(): CategoryDao
    abstract fun habits(): HabitDao
    abstract fun backup(): BackupDao

    companion object {
        fun create(context: Context): NudgeDatabase =
            Room.databaseBuilder(context, NudgeDatabase::class.java, "nudge.db").addCallback(SeedCategories).build()

        val DEFAULT_CATEGORIES = listOf(
            CategoryEntity(1, "Personal", CategoryColor.PLUM, "person", 0, true),
            CategoryEntity(2, "School", CategoryColor.BLUE, "school", 1, true),
            CategoryEntity(3, "Work", CategoryColor.AMBER, "work", 2, true),
            CategoryEntity(4, "Health", CategoryColor.GREEN, "heart", 3, true),
            CategoryEntity(5, "Other", CategoryColor.SLATE, "tag", 4, true),
        )
    }

    /** The only rows the app ever creates on its own. */
    object SeedCategories : Callback() {
        override fun onCreate(db: SupportSQLiteDatabase) {
            DEFAULT_CATEGORIES.forEach {
                db.execSQL(
                    "INSERT INTO categories (id, name, color, icon, position, isBuiltIn) VALUES (?, ?, ?, ?, ?, ?)",
                    arrayOf<Any>(it.id, it.name, it.color.name, it.icon, it.position, 1),
                )
            }
        }
    }
}
