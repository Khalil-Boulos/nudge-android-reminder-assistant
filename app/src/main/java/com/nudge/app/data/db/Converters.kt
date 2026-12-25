package com.nudge.app.data.db

import androidx.room.TypeConverter
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/** Dates as epoch days, times as minutes of the day, instants as epoch milliseconds: all sortable in SQL. */
class Converters {
    @TypeConverter fun dateToDay(date: LocalDate?): Long? = date?.toEpochDay()
    @TypeConverter fun dayToDate(day: Long?): LocalDate? = day?.let(LocalDate::ofEpochDay)

    @TypeConverter fun timeToMinute(time: LocalTime?): Int? = time?.let { it.hour * 60 + it.minute }
    @TypeConverter fun minuteToTime(minute: Int?): LocalTime? = minute?.let { LocalTime.of(it / 60, it % 60) }

    @TypeConverter fun instantToMillis(instant: Instant?): Long? = instant?.toEpochMilli()
    @TypeConverter fun millisToInstant(millis: Long?): Instant? = millis?.let(Instant::ofEpochMilli)

    @TypeConverter fun timesToText(times: List<LocalTime>): String = times.joinToString(",") { (it.hour * 60 + it.minute).toString() }
    @TypeConverter fun textToTimes(text: String): List<LocalTime> = ints(text).map { LocalTime.of(it / 60, it % 60) }

    @TypeConverter fun intsToText(values: List<Int>): String = values.joinToString(",")
    @TypeConverter fun textToInts(text: String): List<Int> = ints(text)

    /** One bit per weekday, Monday lowest. */
    @TypeConverter fun daysToMask(days: Set<DayOfWeek>): Int = days.fold(0) { mask, day -> mask or (1 shl (day.value - 1)) }
    @TypeConverter fun maskToDays(mask: Int): Set<DayOfWeek> = DayOfWeek.entries.filter { mask and (1 shl (it.value - 1)) != 0 }.toSet()

    private fun ints(text: String) = if (text.isEmpty()) emptyList() else text.split(',').map(String::toInt)
}
