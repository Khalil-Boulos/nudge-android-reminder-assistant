package com.nudge.app.domain.format

import com.nudge.app.domain.model.HabitSchedule
import com.nudge.app.domain.model.MonthlyMode
import com.nudge.app.domain.model.Recurrence
import com.nudge.app.domain.model.RepeatUnit
import com.nudge.app.domain.model.Slot
import com.nudge.app.domain.schedule.ScheduleEngine
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Dates, times and repeat rules in words, following the user's clock and date order. */
class Formats(
    val is24Hour: Boolean = false,
    val dayFirst: Boolean = true,
    val weekStart: DayOfWeek = DayOfWeek.MONDAY,
    private val locale: Locale = Locale.ENGLISH,
) {
    private val timeFormat = pattern(if (is24Hour) "HH:mm" else "h:mm a")
    private val dayFormat = pattern(if (dayFirst) "EEE d MMM" else "EEE, MMM d")
    private val dayYearFormat = pattern(if (dayFirst) "d MMM yyyy" else "MMM d, yyyy")
    private val longFormat = pattern(if (dayFirst) "EEEE, d MMMM" else "EEEE, MMMM d")
    private val monthFormat = pattern("MMMM yyyy")
    private val monthNameFormat = pattern("MMMM")
    private val monthYearFormat = pattern("MMM yyyy")
    private val shortDateFormat = pattern(if (dayFirst) "d MMM" else "MMM d")

    private fun pattern(text: String) = DateTimeFormatter.ofPattern(text, locale)

    fun time(time: LocalTime): String = time.format(timeFormat)

    fun times(times: List<LocalTime>): String = times.sorted().joinToString(", ", transform = ::time)

    /** "Today", "Tomorrow", "Sat 26 Dec", or with the year once it is not obvious. */
    fun day(date: LocalDate, today: LocalDate): String = when (ChronoUnit.DAYS.between(today, date)) {
        0L -> "Today"
        1L -> "Tomorrow"
        -1L -> "Yesterday"
        in -180L..330L -> date.format(dayFormat)
        else -> date.format(dayYearFormat)
    }

    fun shortDate(date: LocalDate): String = date.format(shortDateFormat)
    fun longDay(date: LocalDate): String = date.format(longFormat)
    fun month(month: YearMonth): String = month.format(monthFormat)

    /** For a large title with buttons next to it: "December", or "Jan 2027" once it is another year. */
    fun monthTitle(month: YearMonth, today: LocalDate): String =
        month.format(if (month.year == today.year) monthNameFormat else monthYearFormat)
    fun weekday(day: DayOfWeek, style: TextStyle = TextStyle.SHORT): String = day.getDisplayName(style, locale)

    /** "Today, 7:00 PM", or just the day for all-day tasks. */
    fun slot(slot: Slot, today: LocalDate): String =
        slot.time?.let { "${day(slot.date, today)}, ${time(it)}" } ?: day(slot.date, today)

    /** The same in the middle of a sentence: "today at 7:00 PM", "Sat 26 Dec at 7:00 PM". */
    fun slotInSentence(slot: Slot, today: LocalDate): String =
        dayInSentence(slot.date, today) + (slot.time?.let { " at ${time(it)}" } ?: "")

    fun dayInSentence(date: LocalDate, today: LocalDate): String =
        if (ChronoUnit.DAYS.between(today, date) in -1..1) day(date, today).lowercase(locale) else day(date, today)

    /** How far away a deadline is, in words. */
    fun countdown(date: LocalDate, today: LocalDate): String {
        val days = ChronoUnit.DAYS.between(today, date)
        return when {
            days == 0L -> "Today"
            days == 1L -> "Tomorrow"
            days in 2..13 -> "in $days days"
            days in 14..59 -> "in ${days / 7} weeks"
            days >= 60 -> "in ${ChronoUnit.MONTHS.between(today, date).coerceAtLeast(2)} months"
            days == -1L -> "Yesterday"
            else -> "${-days} days ago"
        }
    }

    fun duration(minutes: Int): String = when {
        minutes % 10_080 == 0 && minutes > 0 -> plural(minutes / 10_080, "week")
        minutes % 1_440 == 0 && minutes > 0 -> plural(minutes / 1_440, "day")
        minutes % 60 == 0 && minutes > 0 -> plural(minutes / 60, "hour")
        minutes > 60 -> "${minutes / 60} h ${minutes % 60} min"
        else -> "$minutes min"
    }

    fun lead(minutes: Int): String = "${duration(minutes)} before"

    /** "Every weekday", "Every 2 weeks on Mon & Fri", "Monthly on the 2nd Tue". */
    fun repeat(rule: Recurrence, start: LocalDate): String {
        val text = when (rule.unit) {
            RepeatUnit.DAY -> every(rule.interval, "day")
            RepeatUnit.WEEK -> weekly(rule, start)
            RepeatUnit.MONTH -> monthly(rule, start)
            RepeatUnit.YEAR -> every(rule.interval, "year") + " on " + shortDate(start)
        }
        return if (rule.until != null) "$text until ${shortDate(rule.until)}" else text
    }

    private fun weekly(rule: Recurrence, start: LocalDate): String {
        val days = rule.daysOfWeek.ifEmpty { setOf(start.dayOfWeek) }
        if (rule.interval == 1) {
            when (days) {
                DayOfWeek.entries.toSet() -> return "Every day"
                Recurrence.WEEKDAYS -> return "Every weekday"
                Recurrence.WEEKEND -> return "Every weekend"
            }
            return "Every " + days(days)
        }
        return every(rule.interval, "week") + " on " + days(days)
    }

    private fun monthly(rule: Recurrence, start: LocalDate): String {
        val base = if (rule.interval == 1) "Monthly" else every(rule.interval, "month")
        return base + " on " + monthlyDetail(rule.monthlyMode, start)
    }

    fun monthlyDetail(mode: MonthlyMode, start: LocalDate): String {
        val weekday = weekday(start.dayOfWeek)
        return when (mode) {
            MonthlyMode.DAY_OF_MONTH -> "the ${ordinal(start.dayOfMonth)}"
            MonthlyMode.LAST_DAY -> "the last day"
            MonthlyMode.LAST_WEEKDAY -> "the last $weekday"
            MonthlyMode.WEEKDAY_OF_MONTH -> {
                val nth = ScheduleEngine.weekdayOrdinal(start)
                if (nth > 4) "the last $weekday" else "the ${ordinal(nth)} $weekday"
            }
        }
    }

    fun days(days: Set<DayOfWeek>): String {
        val names = days.sortedBy { (it.value - weekStart.value + 7) % 7 }.map { weekday(it) }
        // On its own a day reads better in full: "Every Sunday", but "Every Mon, Wed & Fri".
        return if (names.size < 2) days.joinToString { weekday(it, TextStyle.FULL) } else names.dropLast(1).joinToString(", ") + " & " + names.last()
    }

    fun habitSchedule(schedule: HabitSchedule): String = when (schedule) {
        HabitSchedule.Daily -> "Every day"
        is HabitSchedule.OnDays -> when (schedule.days) {
            DayOfWeek.entries.toSet() -> "Every day"
            Recurrence.WEEKDAYS -> "Weekdays"
            Recurrence.WEEKEND -> "Weekends"
            else -> days(schedule.days)
        }
        is HabitSchedule.TimesPerWeek -> if (schedule.times == 1) "Once a week" else "${schedule.times} times a week"
        is HabitSchedule.EveryNDays -> every(schedule.interval, "day")
    }

    private fun every(interval: Int, unit: String) = if (interval == 1) "Every $unit" else "Every $interval ${unit}s"

    companion object {
        fun plural(count: Int, noun: String): String = if (count == 1) "1 $noun" else "$count ${noun}s"

        fun ordinal(number: Int): String = when {
            number % 100 in 11..13 -> "${number}th"
            number % 10 == 1 -> "${number}st"
            number % 10 == 2 -> "${number}nd"
            number % 10 == 3 -> "${number}rd"
            else -> "${number}th"
        }

        fun greeting(time: LocalTime): String = when (time.hour) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..21 -> "Good evening"
            else -> "Good night"
        }
    }
}
