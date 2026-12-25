package com.nudge.app.domain.schedule

import com.google.common.truth.Truth.assertThat
import com.nudge.app.domain.model.MonthlyMode
import com.nudge.app.domain.model.Recurrence
import com.nudge.app.domain.model.RepeatUnit
import com.nudge.app.domain.model.Schedule
import com.nudge.app.domain.model.Slot
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

class ScheduleEngineTest {

    private fun date(text: String) = LocalDate.parse(text)
    private fun time(text: String) = LocalTime.parse(text)

    private fun dates(schedule: Schedule, count: Int): List<String> =
        generateSequence(ScheduleEngine.firstSlot(schedule)) { ScheduleEngine.nextSlot(schedule, it) }
            .take(count).map { it.date.toString() }.toList()

    @Test
    fun `a one-off happens once`() {
        val schedule = Schedule(date("2026-12-24"), listOf(time("19:00")))
        val first = ScheduleEngine.firstSlot(schedule)!!
        assertThat(first).isEqualTo(Slot(date("2026-12-24"), time("19:00")))
        assertThat(ScheduleEngine.nextSlot(schedule, first)).isNull()
    }

    @Test
    fun `several times a day are visited in order before the next day`() {
        val schedule = Schedule(date("2026-12-24"), listOf(time("20:00"), time("08:00")), Recurrence.daily())
        val slots = generateSequence(ScheduleEngine.firstSlot(schedule)) { ScheduleEngine.nextSlot(schedule, it) }.take(4).toList()
        assertThat(slots).containsExactly(
            Slot(date("2026-12-24"), time("08:00")), Slot(date("2026-12-24"), time("20:00")),
            Slot(date("2026-12-25"), time("08:00")), Slot(date("2026-12-25"), time("20:00")),
        ).inOrder()
    }

    @Test
    fun `daily with an interval keeps its rhythm`() {
        assertThat(dates(Schedule(date("2026-12-30"), recurrence = Recurrence.daily(3)), 3))
            .containsExactly("2026-12-30", "2027-01-02", "2027-01-05").inOrder()
    }

    @Test
    fun `weekly on chosen days starts at the first match`() {
        val rule = Recurrence.weekly(DayOfWeek.MONDAY, DayOfWeek.FRIDAY)
        assertThat(dates(Schedule(date("2026-12-24"), recurrence = rule), 4))
            .containsExactly("2026-12-25", "2026-12-28", "2027-01-01", "2027-01-04").inOrder()
    }

    @Test
    fun `every other week skips the week between`() {
        val rule = Recurrence.weekly(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY, interval = 2)
        assertThat(dates(Schedule(date("2026-12-24"), recurrence = rule), 4))
            .containsExactly("2026-12-24", "2027-01-05", "2027-01-07", "2027-01-19").inOrder()
    }

    @Test
    fun `monthly on the 31st falls back to the last day and recovers`() {
        assertThat(dates(Schedule(date("2027-01-31"), recurrence = Recurrence.monthly()), 4))
            .containsExactly("2027-01-31", "2027-02-28", "2027-03-31", "2027-04-30").inOrder()
    }

    @Test
    fun `monthly by weekday`() {
        val second = Schedule(date("2026-12-08"), recurrence = Recurrence.monthly(mode = MonthlyMode.WEEKDAY_OF_MONTH))
        assertThat(dates(second, 3)).containsExactly("2026-12-08", "2027-01-12", "2027-02-09").inOrder()
        val last = Schedule(date("2026-12-25"), recurrence = Recurrence.monthly(mode = MonthlyMode.LAST_WEEKDAY))
        assertThat(dates(last, 3)).containsExactly("2026-12-25", "2027-01-29", "2027-02-26").inOrder()
        val lastDay = Schedule(date("2026-12-31"), recurrence = Recurrence.monthly(mode = MonthlyMode.LAST_DAY))
        assertThat(dates(lastDay, 3)).containsExactly("2026-12-31", "2027-01-31", "2027-02-28").inOrder()
    }

    @Test
    fun `a leap day birthday stays anchored`() {
        assertThat(dates(Schedule(date("2028-02-29"), recurrence = Recurrence.yearly()), 5))
            .containsExactly("2028-02-29", "2029-02-28", "2030-02-28", "2031-02-28", "2032-02-29").inOrder()
    }

    @Test
    fun `nothing happens after the end date`() {
        val schedule = Schedule(date("2026-12-24"), recurrence = Recurrence.daily().copy(until = date("2026-12-26")))
        assertThat(dates(schedule, 10)).containsExactly("2026-12-24", "2026-12-25", "2026-12-26").inOrder()
    }

    @Test
    fun `finds the occurrence at or after a moment`() {
        val daily = Schedule(date("2026-12-01"), listOf(time("08:00"), time("20:00")), Recurrence.daily())
        val at = { text: String -> ScheduleEngine.slotAtOrAfter(daily, date("2026-12-24").atTime(time(text))) }
        assertThat(at("07:00")).isEqualTo(Slot(date("2026-12-24"), time("08:00")))
        assertThat(at("08:00")).isEqualTo(Slot(date("2026-12-24"), time("08:00")))
        assertThat(at("12:00")).isEqualTo(Slot(date("2026-12-24"), time("20:00")))
        assertThat(at("21:00")).isEqualTo(Slot(date("2026-12-25"), time("08:00")))
        val allDay = Schedule(date("2026-12-24"))
        assertThat(ScheduleEngine.slotAtOrAfter(allDay, date("2026-12-24").atTime(15, 0))).isEqualTo(Slot(date("2026-12-24")))
    }

    @Test
    fun `lists the occurrences that started while the phone was off`() {
        val daily = Schedule(date("2026-12-20"), listOf(time("19:00")), Recurrence.daily())
        val started = ScheduleEngine.startedSlots(daily, Slot(date("2026-12-20"), time("19:00")), date("2026-12-23").atTime(12, 0))
        assertThat(started.map { it.date.toString() }).containsExactly("2026-12-21", "2026-12-22").inOrder()
    }

    @Test
    fun `next date never precedes the start and always matches the rule`() {
        val rules = RepeatUnit.entries.flatMap { unit -> listOf(1, 2, 5).map { Recurrence(unit, it) } } +
            MonthlyMode.entries.map { Recurrence.monthly(mode = it) }
        val start = date("2026-01-31")
        for (rule in rules) {
            val schedule = Schedule(start, recurrence = rule)
            var from = start.minusDays(10)
            while (from < start.plusDays(900)) {
                val next = ScheduleEngine.nextDate(schedule, from)!!
                assertThat(next).isAtLeast(maxOf(from, start))
                assertThat(ScheduleEngine.occursOn(schedule, next)).isTrue()
                from = from.plusDays(17)
            }
        }
    }
}
