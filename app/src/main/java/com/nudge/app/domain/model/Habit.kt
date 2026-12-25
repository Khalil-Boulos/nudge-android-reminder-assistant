package com.nudge.app.domain.model

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

data class Habit(
    val id: Long = 0,
    val name: String,
    val icon: String,
    val color: CategoryColor,
    val schedule: HabitSchedule = HabitSchedule.Daily,
    /** How many check-ins complete a day, e.g. 8 glasses of water. */
    val target: Int = 1,
    val unit: String = "",
    val reminderTimes: List<LocalTime> = emptyList(),
    val startDate: LocalDate,
    val position: Int = 0,
    val isArchived: Boolean = false,
    val createdAt: Instant,
    val alert: AlertState = AlertState(scheduledAt = createdAt),
    /** The day the last reminder was about. One from 11 PM may well be answered after midnight. */
    val remindedFor: LocalDate? = null,
)

sealed interface HabitSchedule {
    data object Daily : HabitSchedule
    data class OnDays(val days: Set<DayOfWeek>) : HabitSchedule {
        init { require(days.isNotEmpty()) { "A habit needs at least one day" } }
    }

    /** Any [times] days of the week; which ones is up to the user. */
    data class TimesPerWeek(val times: Int) : HabitSchedule {
        init { require(times in 1..7) { "Times per week must be 1 to 7, was $times" } }
    }

    data class EveryNDays(val interval: Int) : HabitSchedule {
        init { require(interval >= 1) { "An interval must be at least 1, was $interval" } }
    }
}

data class HabitEntry(val habitId: Long, val date: LocalDate, val count: Int)

data class HabitWithEntries(val habit: Habit, val entries: List<HabitEntry>) {
    val countByDate: Map<LocalDate, Int> by lazy { entries.associate { it.date to it.count } }

    fun countOn(date: LocalDate): Int = countByDate[date] ?: 0
    fun isDoneOn(date: LocalDate): Boolean = countOn(date) >= habit.target
    fun progressOn(date: LocalDate): Float = (countOn(date).toFloat() / habit.target).coerceIn(0f, 1f)
}
