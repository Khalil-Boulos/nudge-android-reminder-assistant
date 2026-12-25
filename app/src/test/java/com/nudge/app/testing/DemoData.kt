package com.nudge.app.testing

import com.nudge.app.di.AppContainer
import com.nudge.app.domain.model.CategoryColor
import com.nudge.app.domain.model.Habit
import com.nudge.app.domain.model.HabitSchedule
import com.nudge.app.domain.model.Priority
import com.nudge.app.domain.model.Recurrence
import com.nudge.app.domain.task.DraftItem
import com.nudge.app.domain.task.TaskDraft
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/** A believable Thursday, entered through the same actions the app uses. */
object DemoData {
    const val NOW = "2026-12-17T14:35"
    val today: LocalDate = LocalDate.parse("2026-12-17")

    suspend fun fill(container: AppContainer, clock: FakeClock) {
        val category = container.categories.all().associate { it.name to it.id }
        suspend fun add(
            title: String, day: LocalDate?, time: String? = null, priority: Priority = Priority.MEDIUM, group: String = "Personal",
            recurrence: Recurrence? = null, description: String = "", checklist: List<Pair<String, Boolean>> = emptyList(), leads: List<Int> = emptyList(),
        ): Long = container.taskActions.create(
            TaskDraft(
                title = title, description = description, categoryId = category.getValue(group), priority = priority, date = day,
                times = listOfNotNull(time?.let(LocalTime::parse)), recurrence = recurrence, leadMinutes = leads,
                checklist = checklist.mapIndexed { i, (text, done) -> DraftItem(i, text, done) },
            ),
            fallbackCategory = 1,
        )

        clock.set("2026-12-16T09:00")
        add("Return the library books", LocalDate.parse("2026-12-16"), "17:00", Priority.HIGH, "School")
        clock.set("2026-12-17T07:00")
        val run = add("Morning run", today, "07:30", group = "Health", recurrence = Recurrence.weekly(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY, DayOfWeek.SATURDAY))
        val dentist = add("Call the dentist", today, "10:00", group = "Health")
        val application = add(
            "Finish university application", today, "19:00", Priority.URGENT, "School", description = "Portal closes at midnight.",
            checklist = listOf("Motivation letter" to true, "Upload transcripts" to true, "Pay the fee" to false, "Submit" to false), leads = listOf(60),
        )
        add("Pay the internet bill", today, null, Priority.HIGH)
        add("Water the plants", today, "18:00", Priority.LOW, recurrence = Recurrence.daily(3))
        add("Team stand-up", LocalDate.parse("2026-12-18"), "09:30", group = "Work", recurrence = Recurrence.weekly(*Recurrence.WEEKDAYS.toTypedArray()))
        add("Call grandma", LocalDate.parse("2026-12-20"), "17:00", recurrence = Recurrence.weekly(DayOfWeek.SUNDAY))
        add("Buy a present for Mia", LocalDate.parse("2026-12-21"), null)
        add("Submit lab report", LocalDate.parse("2026-12-22"), "23:00", Priority.HIGH, "School")
        add("Read \u201CThinking, Fast and Slow\u201D", null, null, Priority.LOW)
        clock.set("2026-12-17T08:10")
        container.taskActions.complete(run)
        clock.set("2026-12-17T10:20")
        container.taskActions.complete(dentist)
        container.tasks.addNote(application, "Reference number: 2214-A", clock.now())

        clock.set("2026-10-20T08:00")
        val water = container.habitActions.create(Habit(name = "Drink water", icon = "water", color = CategoryColor.BLUE, target = 8, unit = "glasses", startDate = today, createdAt = clock.now()))
        val read = container.habitActions.create(
            Habit(name = "Read 20 pages", icon = "book", color = CategoryColor.AMBER, startDate = today, createdAt = clock.now(), reminderTimes = listOf(LocalTime.of(21, 30))),
        )
        val stretch = container.habitActions.create(Habit(name = "Stretch", icon = "meditate", color = CategoryColor.TEAL, startDate = today, createdAt = clock.now()))
        val workout = container.habitActions.create(
            Habit(name = "Workout", icon = "fitness", color = CategoryColor.ROSE, schedule = HabitSchedule.TimesPerWeek(3), startDate = today, createdAt = clock.now()),
        )
        clock.set(NOW)
        val days = ChronoUnit.DAYS.between(LocalDate.parse("2026-10-20"), today)
        for (ago in 0..days) {
            val date = today.minusDays(ago)
            val seed = (ago * 7 + 3) % 11
            container.habits.setCount(water, date, if (ago == 0L) 5 else if (seed == 4L) 4 else 8)
            if (ago in 1..12 || (ago > 13 && seed != 2L && seed != 5L)) container.habits.setCount(read, date, 1)
            if (ago == 0L || seed != 7L) container.habits.setCount(stretch, date, 1)
            if (date.dayOfWeek in setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.SATURDAY)) container.habits.setCount(workout, date, 1)
        }
        container.engine.sync()
    }

}
