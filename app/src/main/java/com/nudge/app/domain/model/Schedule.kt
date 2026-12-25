package com.nudge.app.domain.model

import com.nudge.app.domain.settings.LocalDateSerializer
import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * When a task happens: a start date, the reminder times on each of its days (none = all day), and an
 * optional repeat rule.
 */
data class Schedule(
    val startDate: LocalDate,
    val times: List<LocalTime> = emptyList(),
    val recurrence: Recurrence? = null,
)

/** One concrete occurrence of a schedule. A `null` [time] means "that day", not midnight. */
data class Slot(val date: LocalDate, val time: LocalTime? = null) : Comparable<Slot> {
    /** The wall-clock moment this occurrence begins; all-day occurrences begin with the day. */
    val startsAt: LocalDateTime get() = date.atTime(time ?: LocalTime.MIDNIGHT)

    override fun compareTo(other: Slot): Int = startsAt.compareTo(other.startsAt)
}

@Serializable
enum class RepeatUnit { DAY, WEEK, MONTH, YEAR }

@Serializable
enum class MonthlyMode {
    /** "On the 31st", falling back to the last day in shorter months. */
    DAY_OF_MONTH,

    /** "On the second Tuesday", taken from the start date. A fifth weekday falls back to the last one. */
    WEEKDAY_OF_MONTH,

    /** "On the last Friday", taken from the start date's weekday. */
    LAST_WEEKDAY,

    LAST_DAY,
}

@Serializable
data class Recurrence(
    val unit: RepeatUnit,
    val interval: Int = 1,
    /** Only used with [RepeatUnit.WEEK]; empty means the start date's weekday. */
    val daysOfWeek: Set<DayOfWeek> = emptySet(),
    /** Only used with [RepeatUnit.MONTH]. */
    val monthlyMode: MonthlyMode = MonthlyMode.DAY_OF_MONTH,
    /** Last day the task may occur, inclusive. */
    @Serializable(LocalDateSerializer::class)
    val until: LocalDate? = null,
) {
    init {
        require(interval >= 1) { "A repeat interval must be at least 1, was $interval" }
    }

    companion object {
        val WEEKDAYS: Set<DayOfWeek> =
            setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)
        val WEEKEND: Set<DayOfWeek> = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)

        fun daily(interval: Int = 1) = Recurrence(RepeatUnit.DAY, interval)
        fun weekly(vararg days: DayOfWeek, interval: Int = 1) = Recurrence(RepeatUnit.WEEK, interval, days.toSet())
        fun monthly(interval: Int = 1, mode: MonthlyMode = MonthlyMode.DAY_OF_MONTH) =
            Recurrence(RepeatUnit.MONTH, interval, monthlyMode = mode)
        fun yearly(interval: Int = 1) = Recurrence(RepeatUnit.YEAR, interval)
    }
}
