package com.nudge.app.domain.schedule

import com.nudge.app.domain.model.MonthlyMode
import com.nudge.app.domain.model.Recurrence
import com.nudge.app.domain.model.RepeatUnit
import com.nudge.app.domain.model.Schedule
import com.nudge.app.domain.model.Slot
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** Works out when a [Schedule] occurs. Pure date arithmetic: no clock, no time zone, no Android. */
object ScheduleEngine {

    /** Enough to walk several months of an hourly schedule after the phone has been off. */
    private const val MAX_STEPS = 5_000

    fun firstSlot(schedule: Schedule): Slot? {
        val date = nextDate(schedule, schedule.startDate) ?: return null
        return Slot(date, schedule.times.minOrNull())
    }

    /** The occurrence that follows [after], or `null` when the schedule has run out. */
    fun nextSlot(schedule: Schedule, after: Slot): Slot? {
        if (after.time != null && occursOn(schedule, after.date)) {
            schedule.times.filter { it > after.time }.minOrNull()?.let { return Slot(after.date, it) }
        }
        val date = nextDate(schedule, after.date.plusDays(1)) ?: return null
        return Slot(date, schedule.times.minOrNull())
    }

    /** First occurrence that starts at or after [moment]. */
    fun slotAtOrAfter(schedule: Schedule, moment: LocalDateTime): Slot? {
        val today = slotsOn(schedule, moment.toLocalDate())
        // An all-day occurrence counts for its whole day, so "today" still qualifies in the afternoon.
        today.firstOrNull { it.time == null || !it.startsAt.isBefore(moment) }?.let { return it }
        val date = nextDate(schedule, moment.toLocalDate().plusDays(1)) ?: return null
        return Slot(date, schedule.times.minOrNull())
    }

    /** Every occurrence after [after] that has already started by [now], oldest first. */
    fun startedSlots(schedule: Schedule, after: Slot, now: LocalDateTime): List<Slot> {
        val started = mutableListOf<Slot>()
        var slot = nextSlot(schedule, after)
        while (slot != null && !slot.startsAt.isAfter(now) && started.size < MAX_STEPS) {
            started += slot
            slot = nextSlot(schedule, slot)
        }
        return started
    }

    fun slotsOn(schedule: Schedule, date: LocalDate): List<Slot> = when {
        !occursOn(schedule, date) -> emptyList()
        schedule.times.isEmpty() -> listOf(Slot(date))
        else -> schedule.times.sorted().map { Slot(date, it) }
    }

    fun occursOn(schedule: Schedule, date: LocalDate): Boolean = nextDate(schedule, date) == date

    fun datesBetween(schedule: Schedule, from: LocalDate, to: LocalDate): List<LocalDate> {
        val dates = mutableListOf<LocalDate>()
        var date = nextDate(schedule, from)
        while (date != null && !date.isAfter(to)) {
            dates += date
            date = nextDate(schedule, date.plusDays(1))
        }
        return dates
    }

    /** First date on or after [from] on which the schedule occurs. */
    fun nextDate(schedule: Schedule, from: LocalDate): LocalDate? {
        val start = schedule.startDate
        val rule = schedule.recurrence ?: return start.takeIf { !it.isBefore(from) }
        val earliest = maxOf(start, from)
        val date = when (rule.unit) {
            RepeatUnit.DAY -> nextDaily(rule, start, earliest)
            RepeatUnit.WEEK -> nextWeekly(rule, start, earliest)
            RepeatUnit.MONTH -> nextMonthly(rule, start, earliest)
            RepeatUnit.YEAR -> nextYearly(rule, start, earliest)
        }
        return date.takeIf { rule.until == null || !it.isAfter(rule.until) }
    }

    private fun nextDaily(rule: Recurrence, start: LocalDate, earliest: LocalDate): LocalDate {
        val elapsed = ChronoUnit.DAYS.between(start, earliest)
        val steps = (elapsed + rule.interval - 1) / rule.interval
        return start.plusDays(steps * rule.interval)
    }

    private fun nextWeekly(rule: Recurrence, start: LocalDate, earliest: LocalDate): LocalDate {
        val days = rule.daysOfWeek.ifEmpty { setOf(start.dayOfWeek) }
        val firstWeek = start.mondayOfWeek()
        var date = earliest
        while (true) {
            val monday = date.mondayOfWeek()
            val phase = ChronoUnit.WEEKS.between(firstWeek, monday) % rule.interval
            if (phase == 0L) {
                if (date.dayOfWeek in days) return date
                date = date.plusDays(1)
            } else {
                date = monday.plusWeeks(rule.interval - phase)
            }
        }
    }

    private fun nextMonthly(rule: Recurrence, start: LocalDate, earliest: LocalDate): LocalDate {
        val firstMonth = YearMonth.from(start)
        var step = ChronoUnit.MONTHS.between(firstMonth, YearMonth.from(earliest)) / rule.interval
        while (true) {
            val date = dateInMonth(firstMonth.plusMonths(step * rule.interval), rule.monthlyMode, start)
            if (!date.isBefore(earliest)) return date
            step++
        }
    }

    private fun dateInMonth(month: YearMonth, mode: MonthlyMode, start: LocalDate): LocalDate = when (mode) {
        MonthlyMode.DAY_OF_MONTH -> month.atDay(minOf(start.dayOfMonth, month.lengthOfMonth()))
        MonthlyMode.LAST_DAY -> month.atEndOfMonth()
        MonthlyMode.LAST_WEEKDAY -> month.atEndOfMonth().with(TemporalAdjusters.previousOrSame(start.dayOfWeek))
        MonthlyMode.WEEKDAY_OF_MONTH -> {
            val ordinal = weekdayOrdinal(start)
            if (ordinal > 4) {
                dateInMonth(month, MonthlyMode.LAST_WEEKDAY, start)
            } else {
                month.atDay(1).with(TemporalAdjusters.dayOfWeekInMonth(ordinal, start.dayOfWeek))
            }
        }
    }

    // Adding years to the original date (rather than to the previous occurrence) keeps 29 February anchored.
    private fun nextYearly(rule: Recurrence, start: LocalDate, earliest: LocalDate): LocalDate {
        var step = ((earliest.year - start.year) / rule.interval).coerceAtLeast(0)
        while (true) {
            val date = start.plusYears(step.toLong() * rule.interval)
            if (!date.isBefore(earliest)) return date
            step++
        }
    }

    /** Which weekday of its month [date] is, 1 to 5: 14 July 2026 is the 2nd Tuesday. */
    fun weekdayOrdinal(date: LocalDate): Int = (date.dayOfMonth - 1) / 7 + 1

    private fun LocalDate.mondayOfWeek(): LocalDate = with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
}
