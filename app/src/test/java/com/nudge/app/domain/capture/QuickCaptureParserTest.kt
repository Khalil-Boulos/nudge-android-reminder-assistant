package com.nudge.app.domain.capture

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.nudge.app.domain.model.Category
import com.nudge.app.domain.model.CategoryColor
import com.nudge.app.domain.model.MonthlyMode
import com.nudge.app.domain.model.Priority
import com.nudge.app.domain.model.Recurrence
import com.nudge.app.domain.model.RepeatUnit
import org.junit.Test
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SATURDAY
import java.time.DayOfWeek.SUNDAY
import java.time.DayOfWeek.THURSDAY
import java.time.DayOfWeek.TUESDAY
import java.time.DayOfWeek.WEDNESDAY
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.random.Random

class QuickCaptureParserTest {

    /** Thursday 24 December 2026, 10:00. */
    private val now = LocalDateTime.of(2026, 12, 24, 10, 0)
    private val today = now.toLocalDate()

    private val categories = listOf("Personal", "School", "Work", "Health", "Other").mapIndexed { i, name ->
        Category(id = i + 1L, name = name, color = CategoryColor.BLUE, icon = "tag")
    }
    private val parser = QuickCaptureParser(categories)

    private fun parse(text: String, at: LocalDateTime = now) = parser.parse(text, at)

    /** One expected reading. Dates are `MM-dd`; anything in January onwards is 2027. */
    private data class Case(
        val input: String,
        val title: String,
        val date: String? = null,
        val times: List<String> = emptyList(),
        val repeat: Recurrence? = null,
    )

    private fun check(vararg cases: Case) {
        val failures = cases.mapNotNull { case ->
            val got = parse(case.input)
            val expectedDate = case.date?.let {
                val (month, day) = it.split("-").map(String::toInt)
                LocalDate.of(if (month == 12) 2026 else 2027, month, day)
            }
            val expected = "'${case.title}' $expectedDate ${case.times} ${case.repeat}"
            val actual = "'${got.title}' ${got.date} ${got.times.map { it.toString() }} ${got.recurrence}"
            if (expected == actual) null else "\n  \"${case.input}\"\n    expected $expected\n    but got  $actual"
        }
        assertWithMessage(failures.joinToString("")).that(failures).isEmpty()
    }

    @Test
    fun `examples from the product brief`() = check(
        Case("Remind me to study at 7 PM.", "Study", "12-24", listOf("19:00")),
        Case("Pay the internet bill tomorrow.", "Pay the internet bill", "12-25"),
        Case("Call someone every Sunday.", "Call someone", "12-27", repeat = Recurrence.weekly(SUNDAY)),
        Case("Check my university application next week.", "Check my university application", "12-28"),
    )

    @Test
    fun `plain text stays untouched`() = check(
        Case("Buy milk", "Buy milk"),
        Case("Read 3 chapters", "Read 3 chapters"),
        Case("buy 2 apples and 3 pears", "Buy 2 apples and 3 pears"),
        Case("Put on sun cream", "Put on sun cream"),
        Case("Look at 7 wonders documentary", "Look at 7 wonders documentary"),
        Case("Add 1/2 cup of sugar to list", "Add 1/2 cup of sugar to list"),
        Case("Order iPhone case", "Order iPhone case"),
        Case("iPhone backup", "iPhone backup"),
        Case("Log in", "Log in"),
        Case("Call mom!", "Call mom!"),
        Case("Update to version 2.30", "Update to version 2.30"),
    )

    @Test
    fun `clock times`() = check(
        Case("Call Sam at 7pm", "Call Sam", "12-24", listOf("19:00")),
        Case("Call Sam 7:30 pm", "Call Sam", "12-24", listOf("19:30")),
        Case("Call Sam at 7.30pm", "Call Sam", "12-24", listOf("19:30")),
        Case("Call Sam 19:45", "Call Sam", "12-24", listOf("19:45")),
        Case("Call Sam @ 5 p.m.", "Call Sam", "12-24", listOf("17:00")),
        Case("Lunch with Ana at noon", "Lunch with Ana", "12-24", listOf("12:00")),
        Case("Meeting at half past 3", "Meeting", "12-24", listOf("15:30")),
        Case("Meeting at quarter to four", "Meeting", "12-24", listOf("15:45")),
        Case("at 7 call mom", "Call mom", "12-24", listOf("19:00")),
        Case("remind me at 6 to call mom", "Call mom", "12-24", listOf("18:00")),
        Case("Finish report by 5pm", "Finish report", "12-24", listOf("17:00")),
        Case("Finish report by 5", "Finish report", "12-24", listOf("17:00")),
        Case("wake up at 7 o'clock tomorrow", "Wake up", "12-25", listOf("07:00")),
    )

    @Test
    fun `a time that already passed today means tomorrow`() = check(
        Case("Take out trash at 9am", "Take out trash", "12-25", listOf("09:00")),
        Case("Stretch at 8:15 am", "Stretch", "12-25", listOf("08:15")),
    )

    @Test
    fun `a bare hour picks the next sensible one`() {
        assertThat(parse("study at 7").times).containsExactly(LocalTime.of(19, 0))
        assertThat(parse("study at 11").times).containsExactly(LocalTime.of(11, 0))
        assertThat(parse("study at 7", now.withHour(5)).times).containsExactly(LocalTime.of(7, 0))
        assertThat(parse("dentist tomorrow at 3").times).containsExactly(LocalTime.of(15, 0))
        assertThat(parse("dentist tomorrow at 9").times).containsExactly(LocalTime.of(9, 0))
    }

    @Test
    fun `parts of the day`() = check(
        Case("Gym tomorrow morning", "Gym", "12-25", listOf("09:00")),
        Case("Gym tomorrow morning at 6", "Gym", "12-25", listOf("06:00")),
        Case("Watch the game tonight", "Watch the game", "12-24", listOf("20:00")),
        Case("Watch the game tonight at 9", "Watch the game", "12-24", listOf("21:00")),
        Case("Call grandma this evening", "Call grandma", "12-24", listOf("19:00")),
        Case("Walk the dog in the afternoon", "Walk the dog", "12-24", listOf("15:00")),
        Case("Movie friday night", "Movie", "12-25", listOf("21:00")),
        Case("Take pill at 8 in the morning", "Take pill", "12-25", listOf("08:00")),
    )

    @Test
    fun `several times in one day`() = check(
        Case("Take medicine at 2pm and 8pm", "Take medicine", "12-24", listOf("14:00", "20:00")),
        Case("Take medicine at 8am, 2pm and 8pm", "Take medicine", "12-24", listOf("14:00", "20:00")),
        Case("Take medicine every day at 8am, 2pm and 8pm", "Take medicine", "12-24", listOf("08:00", "14:00", "20:00"), Recurrence.daily()),
        Case("Walk the dog at 7 and 9 pm", "Walk the dog", "12-24", listOf("19:00", "21:00")),
        Case("Check oven at 11 and 2pm", "Check oven", "12-24", listOf("11:00", "14:00")),
        Case("Take antibiotics 3 times a day", "Take antibiotics", "12-24", listOf("08:00", "14:00", "20:00"), Recurrence.daily()),
        Case("Brush teeth twice a day", "Brush teeth", "12-24", listOf("09:00", "21:00"), Recurrence.daily()),
        Case("Drink water every 2 hours from 9am to 5pm", "Drink water", "12-24", listOf("09:00", "11:00", "13:00", "15:00", "17:00"), Recurrence.daily()),
        Case("Drink water every 3 hours", "Drink water", "12-24", listOf("09:00", "12:00", "15:00", "18:00", "21:00"), Recurrence.daily()),
    )

    @Test
    fun `a time range keeps the end as a detail`() {
        val capture = parse("Meeting with Lee tomorrow 3 to 5pm")
        assertThat(capture.title).isEqualTo("Meeting with Lee")
        assertThat(capture.times).containsExactly(LocalTime.of(15, 0))
        assertThat(capture.description).isEqualTo("Until 5:00 PM")
        assertThat(parse("Workshop from 11 to 2pm tomorrow").times).containsExactly(LocalTime.of(11, 0))
    }

    @Test
    fun `relative amounts`() = check(
        Case("Check the oven in 20 minutes", "Check the oven", "12-24", listOf("10:20")),
        Case("Check the oven in 20 mins", "Check the oven", "12-24", listOf("10:20")),
        Case("Leave in an hour", "Leave", "12-24", listOf("11:00")),
        Case("Leave in half an hour", "Leave", "12-24", listOf("10:30")),
        Case("Leave in an hour and a half", "Leave", "12-24", listOf("11:30")),
        Case("Leave in 1 hour 15 minutes", "Leave", "12-24", listOf("11:15")),
        Case("Leave in 2h 30m", "Leave", "12-24", listOf("12:30")),
        Case("Renew pass in 3 days", "Renew pass", "12-27"),
        Case("Renew pass in two weeks", "Renew pass", "01-07"),
        Case("Renew pass in 3 days at 4pm", "Renew pass", "12-27", listOf("16:00")),
        Case("Renew pass 2 weeks from now", "Renew pass", "01-07"),
        Case("Dentist in a couple of months", "Dentist", "02-24"),
        Case("Call back in 16 hours", "Call back", "12-25", listOf("02:00")),
    )

    @Test
    fun `named and relative dates`() = check(
        Case("Buy gifts today", "Buy gifts", "12-24"),
        Case("Pay rent day after tomorrow", "Pay rent", "12-26"),
        Case("Dentist on Friday at 3pm", "Dentist", "12-25", listOf("15:00")),
        Case("Dentist fri 3pm", "Dentist", "12-25", listOf("15:00")),
        Case("Return books on sat", "Return books", "12-26"),
        Case("Return books next friday", "Return books", "01-01"),
        Case("Return books next week friday", "Return books", "01-01"),
        Case("Clean garage this weekend", "Clean garage", "12-26"),
        Case("Clean garage next weekend", "Clean garage", "01-02"),
        Case("Budget review end of the month", "Budget review", "12-31"),
        Case("Submit form by end of week", "Submit form", "12-25"),
        Case("Cancel trial next month", "Cancel trial", "01-01"),
        Case("Submit essay before Monday", "Submit essay", "12-27"),
        Case("Tomorrow remind me to call the bank", "Call the bank", "12-25"),
        Case("remind me tomorrow to pay rent", "Pay rent", "12-25"),
        Case("Book table for Saturday at 8pm", "Book table", "12-26", listOf("20:00")),
    )

    @Test
    fun `calendar dates`() = check(
        Case("Passport renewal 15 March", "Passport renewal", "03-15"),
        Case("Passport renewal on March 15th at 2pm", "Passport renewal", "03-15", listOf("14:00")),
        Case("Party on the 31st", "Party", "12-31"),
        Case("Party on 5th", "Party", "01-05"),
        Case("Exam on 2027-02-03", "Exam", "02-03"),
        Case("Exam on 3/2", "Exam", "02-03"),
        Case("Exam 3/2/2027", "Exam", "02-03"),
        Case("Exam on 12/25", "Exam", "12-25"),
        Case("New year call Jan 1", "New year call", "01-01"),
    )

    @Test
    fun `month first locales read 3 slash 2 as March`() {
        val american = QuickCaptureParser(categories, dayFirst = false)
        assertThat(american.parse("Exam on 3/2", now).date).isEqualTo(LocalDate.of(2027, 3, 2))
        assertThat(american.parse("Exam on 25/12", now).date).isEqualTo(LocalDate.of(2026, 12, 25))
    }

    @Test
    fun `daily and weekly repeats`() = check(
        Case("Take vitamins every day at 9pm", "Take vitamins", "12-24", listOf("21:00"), Recurrence.daily()),
        Case("Take vitamins daily", "Take vitamins", "12-24", repeat = Recurrence.daily()),
        Case("Take vitamins every morning", "Take vitamins", "12-25", listOf("09:00"), Recurrence.daily()),
        Case("Journal every night at 10", "Journal", "12-24", listOf("22:00"), Recurrence.daily()),
        Case("Water plants every 3 days", "Water plants", "12-24", repeat = Recurrence.daily(3)),
        Case("Water plants every other day", "Water plants", "12-24", repeat = Recurrence.daily(2)),
        Case("Standup every weekday at 9:30", "Standup", "12-25", listOf("09:30"), Recurrence(RepeatUnit.WEEK, daysOfWeek = Recurrence.WEEKDAYS)),
        Case("Sleep in on weekends", "Sleep in", "12-26", repeat = Recurrence(RepeatUnit.WEEK, daysOfWeek = Recurrence.WEEKEND)),
        Case("Gym every mon, wed and fri at 6pm", "Gym", "12-25", listOf("18:00"), Recurrence.weekly(MONDAY, WEDNESDAY, FRIDAY)),
        Case("Yoga on Tuesdays and Thursdays at 7am", "Yoga", "12-29", listOf("07:00"), Recurrence.weekly(TUESDAY, THURSDAY)),
        Case("Bins every other Monday", "Bins", "12-28", repeat = Recurrence.weekly(MONDAY, interval = 2)),
        Case("1:1 with Kim every 2 weeks on Tuesday at 11am", "1:1 with Kim", "12-29", listOf("11:00"), Recurrence.weekly(TUESDAY, interval = 2)),
        Case("Weekly on Friday send timesheet", "Send timesheet", "12-25", repeat = Recurrence.weekly(FRIDAY)),
        Case("Study every day except Saturday and Sunday at 5pm", "Study", "12-24", listOf("17:00"), Recurrence(RepeatUnit.WEEK, daysOfWeek = Recurrence.WEEKDAYS)),
        Case("Call dad every friday night", "Call dad", "12-25", listOf("21:00"), Recurrence.weekly(FRIDAY)),
        Case("Review goals every week starting 4 January", "Review goals", "01-04", repeat = Recurrence.weekly(MONDAY)),
    )

    @Test
    fun `monthly and yearly repeats`() = check(
        Case("Pay rent every month on the 1st", "Pay rent", "01-01", repeat = Recurrence.monthly()),
        Case("Pay rent on the 5th of every month", "Pay rent", "01-05", repeat = Recurrence.monthly()),
        Case("Pay rent monthly", "Pay rent", "12-24", repeat = Recurrence.monthly()),
        Case("Close books on the last day of every month", "Close books", "12-31", repeat = Recurrence.monthly(mode = MonthlyMode.LAST_DAY)),
        Case("Board meeting every first monday of the month at 10am", "Board meeting", "01-04", listOf("10:00"), Recurrence.monthly(mode = MonthlyMode.WEEKDAY_OF_MONTH)),
        Case("Drinks last friday of every month", "Drinks", "12-25", repeat = Recurrence.monthly(mode = MonthlyMode.LAST_WEEKDAY)),
        Case("Change filter every 3 months", "Change filter", "12-24", repeat = Recurrence.monthly(3)),
        Case("Mum's birthday every 12 May", "Mum's birthday", "05-12", repeat = Recurrence.yearly()),
        Case("Renew insurance every year on March 3rd", "Renew insurance", "03-03", repeat = Recurrence.yearly()),
    )

    @Test
    fun `repeats can end`() = check(
        Case("Take antibiotics every day at 8pm for 7 days", "Take antibiotics", "12-24", listOf("20:00"), Recurrence.daily().copy(until = LocalDate.of(2026, 12, 30))),
        Case("Practise piano daily until 10 January", "Practise piano", "12-24", repeat = Recurrence.daily().copy(until = LocalDate.of(2027, 1, 10))),
    )

    @Test
    fun `adjectives are not mistaken for repeats`() = check(
        Case("Send weekly report on Friday", "Send weekly report", "12-25"),
        Case("Daily standup at 11am", "Daily standup", "12-24", listOf("11:00"), Recurrence.daily()),
    )

    @Test
    fun `priority words and marks`() {
        assertThat(parse("Submit application tomorrow !!!").priority).isEqualTo(Priority.URGENT)
        assertThat(parse("Submit application !!").priority).isEqualTo(Priority.HIGH)
        assertThat(parse("Submit application !").priority).isEqualTo(Priority.HIGH)
        assertThat(parse("Submit application!").priority).isNull()
        assertThat(parse("Low priority: sort photos").priority).isEqualTo(Priority.LOW)
        assertThat(parse("Submit application p1").priority).isEqualTo(Priority.URGENT)

        val urgent = parse("Urgent: call the bank at 4pm")
        assertThat(urgent.priority).isEqualTo(Priority.URGENT)
        assertThat(urgent.title).isEqualTo("Call the bank")
        // In the middle of a sentence the word carries meaning, so it stays.
        val inside = parse("Sort important papers tomorrow")
        assertThat(inside.priority).isEqualTo(Priority.HIGH)
        assertThat(inside.title).isEqualTo("Sort important papers")
    }

    @Test
    fun `priority words leave the title wherever they stand among the other details`() {
        val cases = listOf(
            Triple("Water the plants in 40 minutes high priority every day", "Water the plants", Priority.HIGH),
            Triple("Take the medicine urgent every day", "Take the medicine", Priority.URGENT),
            Triple("Call the bank urgently tomorrow at 4pm", "Call the bank", Priority.URGENT),
            Triple("Pay the fine tomorrow, it's urgent", "Pay the fine", Priority.URGENT),
            Triple("Submit the form on Friday with high priority", "Submit the form", Priority.HIGH),
            Triple("Tomorrow at 9 urgent: renew the passport", "Renew the passport", Priority.URGENT),
            Triple("Clean the garage on Saturday, it's not urgent", "Clean the garage", Priority.LOW),
            Triple("Sort urgent bills at 4pm", "Sort urgent bills", Priority.URGENT),
        )
        for ((text, title, priority) in cases) {
            val capture = parse(text)
            assertWithMessage(text).that(capture.title).isEqualTo(title)
            assertWithMessage(text).that(capture.priority).isEqualTo(priority)
        }
    }

    @Test
    fun `heads-up alerts`() {
        val capture = parse("Dentist Friday 3pm, remind me 1 hour before")
        assertThat(capture.title).isEqualTo("Dentist")
        assertThat(capture.leadMinutes).containsExactly(60)
        assertThat(parse("Flight tomorrow at 6am 1 day before and 2 hours before").leadMinutes).containsExactly(120, 1440).inOrder()
        assertThat(parse("Exam on Monday, 30 min early").leadMinutes).containsExactly(30)
    }

    @Test
    fun `categories from tags and wording`() {
        val tagged = parse("Finish slides tomorrow #work")
        assertThat(tagged.category?.name).isEqualTo("Work")
        assertThat(tagged.isCategoryGuessed).isFalse()
        assertThat(tagged.title).isEqualTo("Finish slides")

        val guessed = parse("Remind me to study at 7 PM")
        assertThat(guessed.category?.name).isEqualTo("School")
        assertThat(guessed.isCategoryGuessed).isTrue()

        assertThat(parse("Take vitamins").category?.name).isEqualTo("Health")
        assertThat(parse("Zorb the flumph").category).isNull()
        assertThat(parse("Fix #42 on site").title).isEqualTo("Fix #42 on site")
    }

    @Test
    fun `suggestions learn from how earlier tasks were filed`() {
        val history = List(3) { CategorySuggester.FiledTitle("Band rehearsal $it", categoryId = 5) }
        val learned = QuickCaptureParser(categories, CategorySuggester(categories, history))
        assertThat(parse("Rehearsal tomorrow").category).isNull()
        assertThat(learned.parse("Rehearsal tomorrow", now).category?.name).isEqualTo("Other")
    }

    @Test
    fun `quoted text is taken literally`() = check(
        Case("Watch \"Friday Night Lights\" tomorrow at 8pm", "Watch \"Friday Night Lights\"", "12-25", listOf("20:00")),
    )

    @Test
    fun `tokens point at the words that were understood`() {
        val input = "Call Sam every Sunday at 5pm !! #personal"
        val capture = parse(input)
        val words = capture.tokens.associate { it.kind to input.substring(it.start, it.end) }
        assertThat(words).containsExactly(
            TokenKind.REPEAT, "every Sunday",
            TokenKind.TIME, "at 5pm",
            TokenKind.PRIORITY, "!!",
            TokenKind.CATEGORY, "#personal",
        )
    }

    @Test
    fun `only a date leaves an empty title`() {
        assertThat(parse("tomorrow at 5pm").title).isEmpty()
        assertThat(parse("remind me").title).isEmpty()
        assertThat(parse("   ").title).isEmpty()
    }

    @Test
    fun `never crashes on odd input`() {
        val words = listOf(
            "at", "in", "every", "7", "31st", "of", "month", "until", "for", "half", "past", "!!!", "#", "\"", "25:99", "99/99", "0", "next",
            "week", "sun", "february", "29", "30", "noon", "to", "pm", "a", "few", "years", "9999999999", "\u0130", "\u2019", "😀", "every other",
            "-", ",", "from", "last", "day", "before", "minutes", "12am", "midnight", "tonight", "1000000", "days",
        )
        val random = Random(42)
        repeat(4_000) {
            val text = List(random.nextInt(1, 9)) { words.random(random) }.joinToString(" ")
            val capture = try {
                parse(text)
            } catch (e: Exception) {
                throw AssertionError("Crashed on: $text", e)
            }
            capture.tokens.forEach { assertThat(it.end).isAtMost(text.length) }
            assertThat(capture.times.size).isAtMost(24)
        }
    }
}
