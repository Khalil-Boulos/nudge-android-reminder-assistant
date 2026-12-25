@file:UseSerializers(LocalTimeSerializer::class)

package com.nudge.app.domain.habit

import com.nudge.app.domain.model.CategoryColor
import com.nudge.app.domain.model.Habit
import com.nudge.app.domain.model.HabitSchedule
import com.nudge.app.domain.settings.LocalTimeSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import kotlinx.serialization.json.Json
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

@Serializable
enum class ScheduleKind { DAILY, ON_DAYS, PER_WEEK, EVERY_N_DAYS }

/** A habit while it is being set up. Keeps every kind of schedule's values, so switching back and forth loses nothing. */
@Serializable
data class HabitDraft(
    val name: String = "",
    val icon: String = "check",
    val color: String = CategoryColor.BLUE.name,
    val kind: ScheduleKind = ScheduleKind.DAILY,
    val days: Set<DayOfWeek> = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY),
    val timesPerWeek: Int = 3,
    val interval: Int = 2,
    val target: Int = 1,
    val unit: String = "",
    val reminderTimes: List<LocalTime> = emptyList(),
) {
    val isSavable: Boolean get() = name.isNotBlank()
    val tone: CategoryColor get() = CategoryColor.entries.firstOrNull { it.name == color } ?: CategoryColor.BLUE

    val schedule: HabitSchedule
        get() = when (kind) {
            ScheduleKind.DAILY -> HabitSchedule.Daily
            ScheduleKind.ON_DAYS -> if (days.size == 7) HabitSchedule.Daily else HabitSchedule.OnDays(days)
            ScheduleKind.PER_WEEK -> if (timesPerWeek == 7) HabitSchedule.Daily else HabitSchedule.TimesPerWeek(timesPerWeek)
            ScheduleKind.EVERY_N_DAYS -> if (interval == 1) HabitSchedule.Daily else HabitSchedule.EveryNDays(interval)
        }

    fun applyTo(habit: Habit): Habit = habit.copy(
        name = name.trim(), icon = icon, color = tone, schedule = schedule, target = target, unit = unit.trim(), reminderTimes = reminderTimes.distinct().sorted(),
    )

    fun toHabit(today: LocalDate, now: Instant): Habit = applyTo(Habit(name = name, icon = icon, color = tone, startDate = today, createdAt = now))

    fun toJson(): String = Json.encodeToString(serializer(), this)

    companion object {
        fun fromJson(json: String): HabitDraft = Json.decodeFromString(serializer(), json)

        fun of(habit: Habit): HabitDraft {
            val base = HabitDraft(
                name = habit.name, icon = habit.icon, color = habit.color.name, target = habit.target, unit = habit.unit, reminderTimes = habit.reminderTimes,
            )
            return when (val schedule = habit.schedule) {
                HabitSchedule.Daily -> base
                is HabitSchedule.OnDays -> base.copy(kind = ScheduleKind.ON_DAYS, days = schedule.days)
                is HabitSchedule.TimesPerWeek -> base.copy(kind = ScheduleKind.PER_WEEK, timesPerWeek = schedule.times)
                is HabitSchedule.EveryNDays -> base.copy(kind = ScheduleKind.EVERY_N_DAYS, interval = schedule.interval)
            }
        }

        /** Good first habits, ready to be adjusted. */
        val IDEAS = listOf(
            HabitDraft("Drink water", "water", CategoryColor.BLUE.name, target = 8, unit = "glasses", reminderTimes = listOf(LocalTime.of(10, 0), LocalTime.of(14, 0), LocalTime.of(18, 0))),
            HabitDraft("Read", "book", CategoryColor.AMBER.name, reminderTimes = listOf(LocalTime.of(21, 0))),
            HabitDraft("Work out", "fitness", CategoryColor.ROSE.name, kind = ScheduleKind.PER_WEEK, timesPerWeek = 3, reminderTimes = listOf(LocalTime.of(17, 30))),
            HabitDraft("Meditate", "meditate", CategoryColor.TEAL.name, reminderTimes = listOf(LocalTime.of(8, 0))),
            HabitDraft("Study a language", "language", CategoryColor.VIOLET.name, reminderTimes = listOf(LocalTime.of(19, 0))),
            HabitDraft("Go to bed on time", "sleep", CategoryColor.SLATE.name, reminderTimes = listOf(LocalTime.of(22, 0))),
        )
    }
}
