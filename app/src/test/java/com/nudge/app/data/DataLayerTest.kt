package com.nudge.app.data

import android.database.sqlite.SQLiteConstraintException
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.nudge.app.data.backup.BackupCodec
import com.nudge.app.data.backup.BackupException
import com.nudge.app.data.backup.BackupRepository
import com.nudge.app.data.backup.CsvExport
import com.nudge.app.data.backup.RestoreMode
import com.nudge.app.data.repository.CategoryRepository
import com.nudge.app.data.repository.HabitRepository
import com.nudge.app.data.repository.TaskRepository
import com.nudge.app.data.settings.SettingsSerializer
import com.nudge.app.domain.model.AlertState
import com.nudge.app.domain.model.Category
import com.nudge.app.domain.model.CategoryColor
import com.nudge.app.domain.model.Habit
import com.nudge.app.domain.model.HabitSchedule
import com.nudge.app.domain.model.MonthlyMode
import com.nudge.app.domain.model.Outcome
import com.nudge.app.domain.model.Priority
import com.nudge.app.domain.model.Recurrence
import com.nudge.app.domain.model.Schedule
import com.nudge.app.domain.model.Slot
import com.nudge.app.domain.model.Subtask
import com.nudge.app.domain.model.Task
import com.nudge.app.domain.model.TaskStatus
import com.nudge.app.domain.model.VibrationStyle
import com.nudge.app.domain.settings.Settings
import com.nudge.app.domain.settings.ThemeMode
import com.nudge.app.domain.task.TaskLifecycle
import com.nudge.app.testing.FakeClock
import com.nudge.app.testing.fakeSettings
import com.nudge.app.testing.testDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

@RunWith(AndroidJUnit4::class)
class DataLayerTest {

    private val db = testDatabase()
    private val clock = FakeClock("2026-12-24T10:00")
    private val settings = fakeSettings()
    private val tasks = TaskRepository(db)
    private val habits = HabitRepository(db)
    private val categories = CategoryRepository(db)
    private val backups = BackupRepository(db, settings, clock)

    private val today = LocalDate.parse("2026-12-24")

    @After fun close() = db.close()

    private fun task(title: String, schedule: Schedule? = null, category: Long = 1) = Task(
        title = title, categoryId = category, schedule = schedule, createdAt = clock.now(),
        slot = schedule?.let { Slot(it.startDate, it.times.minOrNull()) }, due = schedule?.let { Slot(it.startDate, it.times.minOrNull()) },
    )

    private val everythingSet = Task(
        title = "Everything, \"quoted\" & 😀", description = "Line one\nline two", categoryId = 4, priority = Priority.URGENT,
        schedule = Schedule(
            LocalDate.parse("2026-11-27"), listOf(LocalTime.of(8, 5), LocalTime.of(20, 0)),
            Recurrence.monthly(2, MonthlyMode.LAST_WEEKDAY).copy(daysOfWeek = setOf(DayOfWeek.MONDAY, DayOfWeek.SUNDAY), until = LocalDate.parse("2028-02-29")),
        ),
        slot = Slot(today, LocalTime.of(8, 5)), due = Slot(today.plusDays(1), LocalTime.of(9, 0)),
        leadMinutes = listOf(10, 1440), repeatMinutes = 7, sound = "nudge:glass", vibration = VibrationStyle.DOUBLE,
        postponeCount = 2, createdAt = clock.at("2026-11-20T09:30"), updatedAt = clock.at("2026-12-01T09:30"),
        alert = AlertState(clock.at("2026-12-01T09:30"), clock.at("2026-12-24T08:05"), 3, clock.at("2026-12-24T11:00"), clock.at("2026-12-24T11:00")),
    )

    @Test
    fun `a new database has the five starting categories and nothing else`() = runTest {
        assertThat(categories.all().map { it.name }).containsExactly("Personal", "School", "Work", "Health", "Other").inOrder()
        assertThat(tasks.activeTasks.first()).isEmpty()
        assertThat(habits.habits.first()).isEmpty()
    }

    @Test
    fun `every field of a task survives being stored`() = runTest {
        val id = tasks.create(everythingSet, listOf(Subtask(title = "One"), Subtask(title = "Two", isDone = true)))
        val loaded = tasks.findDetails(id)!!
        assertThat(loaded.task).isEqualTo(everythingSet.copy(id = id))
        assertThat(loaded.subtasks.map { it.title to it.isDone }).containsExactly("One" to false, "Two" to true).inOrder()
    }

    @Test
    fun `active tasks are ordered by when they are due, undated last`() = runTest {
        tasks.create(task("Someday"))
        tasks.create(task("Evening", Schedule(today, listOf(LocalTime.of(19, 0)))))
        tasks.create(task("Tomorrow", Schedule(today.plusDays(1))))
        tasks.create(task("All day", Schedule(today)))
        tasks.create(task("Morning", Schedule(today, listOf(LocalTime.of(8, 0)))))
        assertThat(tasks.activeTasks.first().map { it.task.title }).containsExactly("All day", "Morning", "Evening", "Tomorrow", "Someday").inOrder()
    }

    @Test
    fun `completing can be undone completely`() = runTest {
        val daily = task("Vitamins", Schedule(today, listOf(LocalTime.of(8, 0)), Recurrence.daily()))
        val id = tasks.create(daily, listOf(Subtask(title = "D3", isDone = true), Subtask(title = "B12")))
        val change = tasks.change(id) { TaskLifecycle.complete(it, clock.now(), clock.zone()) }!!

        val after = tasks.findDetails(id)!!
        assertThat(after.task.due!!.date).isEqualTo(today.plusDays(1))
        assertThat(after.subtasks.none { it.isDone }).isTrue()
        assertThat(after.log.single().outcome).isEqualTo(Outcome.COMPLETED)
        assertThat(tasks.closed(10).first().single().task.title).isEqualTo("Vitamins")

        tasks.revert(change)
        val reverted = tasks.findDetails(id)!!
        assertThat(reverted.task).isEqualTo(daily.copy(id = id))
        assertThat(reverted.subtasks.map { it.isDone }).containsExactly(true, false).inOrder()
        assertThat(reverted.log).isEmpty()
    }

    @Test
    fun `deleting can be undone completely`() = runTest {
        val id = tasks.create(everythingSet, listOf(Subtask(title = "One")))
        tasks.addNote(id, "Called, no answer", clock.now())
        tasks.change(id) { TaskLifecycle.skip(it, clock.now(), clock.zone()) }
        val before = tasks.findDetails(id)!!

        val deleted = tasks.delete(id)!!
        assertThat(tasks.findDetails(id)).isNull()
        assertThat(db.backup().subtasks()).isEmpty()
        assertThat(db.backup().notes()).isEmpty()
        assertThat(db.backup().log()).isEmpty()

        tasks.restore(deleted)
        assertThat(tasks.findDetails(id)).isEqualTo(before)
    }

    @Test
    fun `search looks in titles, details, checklists and notes`() = runTest {
        val milk = tasks.create(task("Groceries"), listOf(Subtask(title = "Oat milk")))
        val call = tasks.create(task("Call bank"))
        tasks.addNote(call, "Ask about the 100% rebate", clock.now())
        tasks.create(task("Read").copy(description = "The Milky Way"))
        suspend fun find(text: String) = tasks.search(text).first().map { it.task.title }
        assertThat(find("milk")).containsExactly("Groceries", "Read")
        assertThat(find("BANK")).containsExactly("Call bank")
        assertThat(find("100%")).containsExactly("Call bank")
        assertThat(find("%")).containsExactly("Call bank")
        assertThat(find("_")).isEmpty()
        tasks.delete(milk)
        assertThat(find("oat")).isEmpty()
    }

    @Test
    fun `deleting a category moves its tasks to Other`() = runTest {
        val id = tasks.create(task("Essay", category = 2))
        categories.delete(2)
        assertThat(tasks.find(id)!!.categoryId).isEqualTo(5)
        assertThat(categories.all().map { it.name }).doesNotContain("School")
    }

    @Test
    fun `category names are unique regardless of case`() = runTest {
        assertThat(categories.save(Category(name = "work", color = CategoryColor.ROSE, icon = "tag"))).isFalse()
        assertThat(categories.save(Category(name = "Band", color = CategoryColor.ROSE, icon = "music"))).isTrue()
        assertThat(categories.all().last().name).isEqualTo("Band")
    }

    @Test
    fun `habit check-ins add up and clear`() = runTest {
        val id = habits.create(habit("Water", HabitSchedule.Daily).copy(target = 8))
        habits.setCount(id, today, 3)
        habits.setCount(id, today, 4)
        assertThat(habits.find(id)!!.countOn(today)).isEqualTo(4)
        habits.setCount(id, today, 0)
        assertThat(habits.find(id)!!.entries).isEmpty()
        val deleted = habits.delete(id)!!
        habits.restore(deleted)
        assertThat(habits.find(id)).isEqualTo(deleted)
    }

    private fun habit(name: String, schedule: HabitSchedule) = Habit(
        name = name, icon = "drop", color = CategoryColor.TEAL, schedule = schedule, startDate = today, createdAt = clock.now(),
        reminderTimes = listOf(LocalTime.of(9, 0)), unit = "glasses", remindedFor = today,
    )

    private suspend fun fill() {
        val id = tasks.create(everythingSet, listOf(Subtask(title = "One", isDone = true)))
        tasks.addNote(id, "A note", clock.now())
        tasks.change(id) { TaskLifecycle.complete(it, clock.now(), clock.zone()) }
        tasks.create(task("Someday", category = 5))
        val schedules = listOf(HabitSchedule.Daily, HabitSchedule.OnDays(setOf(DayOfWeek.FRIDAY)), HabitSchedule.TimesPerWeek(3), HabitSchedule.EveryNDays(4))
        schedules.forEachIndexed { i, schedule -> habits.setCount(habits.create(habit("Habit $i", schedule)), today.minusDays(i.toLong()), i + 1) }
        categories.save(Category(name = "Band", color = CategoryColor.ROSE, icon = "music"))
        settings.update { it.copy(userName = "Sam", theme = ThemeMode.DARK, snoozeMinutes = 25, defaultCategoryId = 4, appLock = true) }
    }

    /** Everything that identifies the content, ignoring database ids. */
    private suspend fun content() = backups.export().let { file ->
        val names = file.categories.associate { it.id to it.name }
        Triple(
            file.tasks.map { it.copy(categoryId = 0) to names[it.categoryId] },
            file.habits,
            file.categories.map { it.copy(id = 0) }.toSet(),
        )
    }

    @Test
    fun `a backup restores everything on an empty phone`() = runTest {
        fill()
        val before = content()
        val json = BackupCodec.encode(backups.export())

        backups.deleteEverything()
        settings.update { Settings() }
        assertThat(tasks.activeTasks.first()).isEmpty()

        val result = backups.restore(BackupCodec.decode(json), RestoreMode.REPLACE)
        assertThat(result.tasks).isEqualTo(2)
        assertThat(result.habits).isEqualTo(4)
        assertThat(content()).isEqualTo(before)
        val restored = settings.current()
        assertThat(restored.userName).isEqualTo("Sam")
        assertThat(restored.snoozeMinutes).isEqualTo(25)
        assertThat(restored.appLock).isFalse()
        assertThat(categories.all().single { it.id == restored.defaultCategoryId }.name).isEqualTo("Health")
    }

    @Test
    fun `merging adds only what is missing`() = runTest {
        fill()
        val json = BackupCodec.encode(backups.export())
        tasks.create(task("Only here").copy(createdAt = clock.at("2026-12-24T11:00")))
        assertThat(backups.restore(BackupCodec.decode(json), RestoreMode.MERGE).tasks).isEqualTo(0)
        assertThat(db.backup().tasks()).hasSize(3)
        assertThat(db.backup().habits()).hasSize(4)
        assertThat(categories.all().map { it.name.lowercase() }).containsNoDuplicates()
    }

    @Test
    fun `an unusable file changes nothing`() = runTest {
        fill()
        val before = content()
        assertThrows(BackupException::class.java) { BackupCodec.decode("not json") }
        assertThrows(BackupException::class.java) { BackupCodec.decode("""{"app":"other","format":1,"createdAt":"2026-12-24T10:00:00Z"}""") }
        assertThrows(BackupException::class.java) { BackupCodec.decode("""{"app":"nudge","format":99,"createdAt":"2026-12-24T10:00:00Z"}""") }
        val broken = BackupCodec.encode(backups.export()).replace("\"count\": 3", "\"count\": 300")
        val error = runCatching { backups.restore(BackupCodec.decode(broken), RestoreMode.REPLACE) }.exceptionOrNull()
        assertThat(error).isInstanceOf(BackupException::class.java)
        assertThat(content()).isEqualTo(before)
    }

    @Test
    fun `csv cells are quoted and formulas defused`() = runTest {
        assertThat(CsvExport.cell("plain")).isEqualTo("plain")
        assertThat(CsvExport.cell("a, \"b\"")).isEqualTo("\"a, \"\"b\"\"\"")
        assertThat(CsvExport.cell("=1+1")).isEqualTo("'=1+1")
        fill()
        val csv = CsvExport.tasks(backups.export(), clock.zone())
        assertThat(csv.lines().first()).startsWith("Title,Description,Category")
        assertThat(csv).contains("Every 2 months on the last Fri until 29 Feb")
        assertThat(csv).contains(",1,2026-11-20 09:30,\r\n")
        assertThat(CsvExport.habits(backups.export()).trim().lines()).hasSize(5)
    }

    @Test
    fun `settings survive storage, old files and nonsense`() = runTest {
        val changed = Settings(userName = "Sam", quietStart = LocalTime.of(23, 15), dismissedInsights = setOf("a"), lastBriefingDate = today)
        val out = ByteArrayOutputStream()
        SettingsSerializer.writeTo(changed, out)
        assertThat(SettingsSerializer.readFrom(ByteArrayInputStream(out.toByteArray()))).isEqualTo(changed)
        val old = """{"userName":"Sam","theme":"NEON","someFutureField":1}"""
        assertThat(SettingsSerializer.readFrom(ByteArrayInputStream(old.toByteArray()))).isEqualTo(Settings(userName = "Sam"))
        assertThat(runCatching { SettingsSerializer.readFrom(ByteArrayInputStream("{".toByteArray())) }.isFailure).isTrue()
    }

    @Test
    fun `status and category are guarded by the database`() = runTest {
        val id = tasks.create(task("Done"))
        tasks.change(id) { TaskLifecycle.complete(it, clock.now(), clock.zone()) }
        assertThat(tasks.find(id)!!.status).isEqualTo(TaskStatus.COMPLETED)
        assertThat(tasks.activeTasks.first()).isEmpty()
        assertThat(runCatching { tasks.create(task("Orphan", category = 99)) }.exceptionOrNull()).isInstanceOf(SQLiteConstraintException::class.java)
    }
}
