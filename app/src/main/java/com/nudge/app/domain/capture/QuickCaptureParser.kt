package com.nudge.app.domain.capture

import com.nudge.app.domain.model.Category
import com.nudge.app.domain.model.MonthlyMode
import com.nudge.app.domain.model.Priority
import com.nudge.app.domain.model.Recurrence
import com.nudge.app.domain.model.RepeatUnit
import com.nudge.app.domain.model.Schedule
import com.nudge.app.domain.schedule.ScheduleEngine
import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import kotlin.math.roundToLong

/**
 * Turns everyday English into a reminder, on the device and without a network connection.
 *
 * The sentence is read in passes, most specific first (tags, priority, heads-ups, repeats, dates, times).
 * Each pass masks what it understood, so nothing is read twice, and whatever is left becomes the title.
 */
class QuickCaptureParser(
    private val categories: List<Category> = emptyList(),
    private val suggester: CategorySuggester = CategorySuggester(categories),
    /** Whether "3/4" means 3 April (true) or March 4 (false). */
    private val dayFirst: Boolean = true,
) {
    fun parse(input: String, now: LocalDateTime): Capture = Reading(input, now).capture()

    private inner class Reading(input: String, private val now: LocalDateTime) {
        private val today: LocalDate = now.toLocalDate()
        private val scan = Scan(input)

        private var date: LocalDate? = null
        private var times: List<LocalTime> = emptyList()
        private var repeat: Recurrence? = null
        private var part: DayPart? = null
        private var until: LocalDate? = null
        private var forDays: Long? = null
        private var priority: Priority? = null
        private var priorityWords: IntRange? = null
        private var category: Category? = null
        private var description = ""
        private val leads = mutableListOf<Int>()

        fun capture(): Capture {
            scan.protectQuotes()
            readCategoryTag()
            readPriority()
            readLeads()
            readRepeat()
            readRepeatEnd()
            readRelative()
            readDate()
            readTimes()
            readDayPart()
            settle()
            // "Call the bank, urgent, at 4" loses the word; "Sort urgent bills at 4" needs to keep it.
            priorityWords?.let { if (scan.isAtEdge(it)) scan.drop(it) }

            val title = titleOf(scan.remainder())
            val guessed = if (category == null) suggester.suggest(title) else null
            return Capture(
                title = title,
                date = date,
                times = times,
                recurrence = repeat,
                priority = priority,
                category = category ?: guessed,
                isCategoryGuessed = guessed != null,
                leadMinutes = leads.distinct().sorted(),
                description = description,
                tokens = scan.tokens.sortedBy { it.start },
            )
        }

        // ---- Tags and priority ------------------------------------------------------------------------

        private fun readCategoryTag() {
            for (match in TAG.findAll(scan.text)) {
                val tag = match.groupValues[1]
                val found = categories.firstOrNull { it.name.asTag() == tag }
                    ?: categories.firstOrNull { tag.length >= 3 && it.name.asTag().startsWith(tag) }
                    ?: continue
                category = found
                scan.take(match, TokenKind.CATEGORY)
                return
            }
        }

        private fun String.asTag() = lowercase().filter(Char::isLetterOrDigit)

        private fun readPriority() {
            for ((regex, level) in PRIORITY_MARKS) {
                val match = scan.find(regex) ?: continue
                priority = level
                scan.take(match, TokenKind.PRIORITY)
                return
            }
            for ((regex, level) in PRIORITY_WORDS) {
                val match = scan.find(regex) ?: continue
                priority = level
                priorityWords = match.range
                scan.take(match, TokenKind.PRIORITY, keepInTitle = true)
                return
            }
        }

        // ---- Heads-up alerts --------------------------------------------------------------------------

        private fun readLeads() {
            while (true) {
                val match = scan.find(LEAD) ?: return
                val amount = number(match.groupValues[1])
                val minutes = (amount * minutesIn(match.groupValues[2])).roundToLong().toInt()
                if (minutes > 0) leads += minutes
                scan.take(match, TokenKind.LEAD)
            }
        }

        // ---- Repeats ----------------------------------------------------------------------------------

        private fun readRepeat() {
            readSeveralTimesADay()
            if (repeat == null) readMonthlyByWeekday()
            if (repeat == null) readMonthlyByDay()
            if (repeat == null) readYearlyOnDate()
            if (repeat == null) readWeekdayGroups()
            if (repeat == null) readNamedDays()
            if (repeat == null) readEveryUnit()
            if (repeat == null) readEveryDayPart()
            if (repeat == null) readAdverb()
        }

        /** "every 2 hours from 9am to 5pm", "hourly", "3 times a day". */
        private fun readSeveralTimesADay() {
            scan.find(TIMES_A_DAY)?.let { match ->
                val count = when (val word = match.groupValues[1]) {
                    "once" -> 1
                    "twice" -> 2
                    "thrice" -> 3
                    else -> number(word.removeSuffix("x").substringBefore(" ")).toInt()
                }
                val spread = SPREAD_OVER_DAY[count] ?: return
                repeat = Recurrence.daily()
                times = spread
                scan.take(match, TokenKind.REPEAT)
                return
            }
            val match = scan.find(EVERY_HOURS) ?: return
            val (amount, unit) = match.groupValues[1] to match.groupValues[2]
            val step = when {
                unit.startsWith("min") -> number(amount.ifEmpty { "1" }).toInt()
                else -> (number(amount.ifEmpty { "1" }) * 60).toInt()
            }
            if (step < 15) return
            scan.take(match, TokenKind.REPEAT)
            var from = LocalTime.of(9, 0)
            var to = LocalTime.of(21, 0)
            scan.find(BETWEEN)?.let { window ->
                val start = clock(window.groupValues[1])
                val end = clock(window.groupValues[2])
                if (start != null && end != null) {
                    from = start.resolve(if (end.meridiem == null) null else start.meridiem, preferMorning = true)
                    to = end.resolve(end.meridiem, preferMorning = false)
                    scan.take(window, TokenKind.TIME)
                }
            }
            if (to <= from) to = LocalTime.of(23, 59)
            times = generateSequence(from.toMinutes()) { it + step }
                .takeWhile { it <= to.toMinutes() }.take(MAX_TIMES_PER_DAY)
                .map { LocalTime.of(it / 60, it % 60) }.toList()
            repeat = Recurrence.daily()
        }

        /** "every first Monday of the month", "last Friday of each month". */
        private fun readMonthlyByWeekday() {
            val match = scan.find(MONTHLY_WEEKDAY_EVERY) ?: scan.find(MONTHLY_WEEKDAY_OF) ?: return
            val ordinal = match.groupValues[1]
            val weekday = dayOfWeek(match.groupValues[2]) ?: return
            val last = ordinal == "last"
            val nth = if (last) 0 else ordinalNumber(ordinal) ?: return
            if (nth > 4) return
            val adjuster = if (last) TemporalAdjusters.lastInMonth(weekday) else TemporalAdjusters.dayOfWeekInMonth(nth, weekday)
            date = generateSequence(YearMonth.from(today)) { it.plusMonths(1) }
                .map { it.atDay(1).with(adjuster) }.first { it >= today }
            repeat = Recurrence.monthly(mode = if (last) MonthlyMode.LAST_WEEKDAY else MonthlyMode.WEEKDAY_OF_MONTH)
            scan.take(match, TokenKind.REPEAT)
        }

        /** "every month on the 5th", "1st of every month", "last day of the month". */
        private fun readMonthlyByDay() {
            scan.find(MONTHLY_LAST_DAY)?.let { match ->
                repeat = Recurrence.monthly(mode = MonthlyMode.LAST_DAY)
                date = YearMonth.from(today).atEndOfMonth()
                scan.take(match, TokenKind.REPEAT)
                return
            }
            val match = scan.find(MONTHLY_ON_DAY) ?: scan.find(DAY_OF_EVERY_MONTH) ?: return
            val day = match.groupValues[1].toInt()
            date = nextDayOfMonth(day) ?: return
            repeat = Recurrence.monthly()
            scan.take(match, TokenKind.REPEAT)
        }

        /** "every 25 December", "every year on March 3rd". */
        private fun readYearlyOnDate() {
            val prefix = scan.find(YEARLY_PREFIX) ?: return
            val found = dateAt(prefix.range.last + 1, calendarDateRules) ?: return
            date = found.date
            repeat = Recurrence.yearly()
            scan.take(prefix.range.first..found.range.last, TokenKind.REPEAT)
        }

        /** "every weekday", "on weekends", "every day except Sunday". */
        private fun readWeekdayGroups() {
            scan.find(EVERY_DAY_EXCEPT)?.let { match ->
                val excluded = when {
                    match.groupValues[1].startsWith("weekend") -> Recurrence.WEEKEND
                    else -> daysIn(match.groupValues[1])
                }
                val days = DayOfWeek.entries.toSet() - excluded
                if (days.isNotEmpty()) {
                    repeat = Recurrence(RepeatUnit.WEEK, daysOfWeek = days)
                    scan.take(match, TokenKind.REPEAT)
                }
                return
            }
            val match = scan.find(WEEKDAY_GROUP) ?: return
            val days = if (match.value.contains("weekend")) Recurrence.WEEKEND else Recurrence.WEEKDAYS
            repeat = Recurrence(RepeatUnit.WEEK, daysOfWeek = days)
            scan.take(match, TokenKind.REPEAT)
        }

        /** "every Mon, Wed and Fri", "every other Tuesday", "Mondays and Thursdays". */
        private fun readNamedDays() {
            val match = scan.find(EVERY_NAMED_DAYS) ?: scan.find(PLURAL_DAYS) ?: return
            val every = match.groups.size > 2
            val interval = if (every) intervalOf(match.groupValues[1]) else 1
            val days = daysIn(match.groupValues[if (every) 2 else 1])
            if (days.isEmpty()) return
            repeat = Recurrence(RepeatUnit.WEEK, interval, days)
            scan.take(match, TokenKind.REPEAT)
        }

        /** "every day", "every 3 weeks on Friday", "every other month". */
        private fun readEveryUnit() {
            val match = scan.find(EVERY_UNIT) ?: return
            val interval = intervalOf(match.groupValues[1])
            repeat = unitRepeat(match.groupValues[2], interval, daysIn(match.groupValues[3]))
            scan.take(match, TokenKind.REPEAT)
        }

        private fun readEveryDayPart() {
            val match = scan.find(EVERY_DAY_PART) ?: return
            repeat = Recurrence.daily()
            part = DayPart.of(match.groupValues[1].ifEmpty { "night" })
            scan.take(match, TokenKind.REPEAT)
        }

        /** "daily", "weekly on Friday". At the start of a sentence the word doubles as part of the title. */
        private fun readAdverb() {
            val match = scan.find(ADVERB) ?: scan.find(LEADING_ADVERB) ?: return
            val word = match.groupValues[1]
            val days = daysIn(match.groupValues.getOrElse(2) { "" })
            repeat = when (word) {
                "daily", "everyday" -> Recurrence.daily()
                "weekly" -> Recurrence(RepeatUnit.WEEK, daysOfWeek = days)
                "biweekly", "bi-weekly", "fortnightly" -> Recurrence(RepeatUnit.WEEK, 2, days)
                "monthly" -> Recurrence.monthly()
                "quarterly" -> Recurrence.monthly(3)
                else -> Recurrence.yearly()
            }
            scan.take(match, TokenKind.REPEAT, keepInTitle = match.groups.size < 3)
        }

        private fun unitRepeat(unit: String, interval: Int, days: Set<DayOfWeek>): Recurrence = when (unit) {
            "day" -> Recurrence.daily(interval)
            "fortnight" -> Recurrence(RepeatUnit.WEEK, interval * 2, days)
            "week" -> Recurrence(RepeatUnit.WEEK, interval, days)
            "month" -> Recurrence.monthly(interval)
            "quarter" -> Recurrence.monthly(interval * 3)
            else -> Recurrence.yearly(interval)
        }

        /** "until 3 March", "for 2 weeks". Only meaningful once something repeats. */
        private fun readRepeatEnd() {
            if (repeat == null) return
            scan.find(UNTIL)?.let { match ->
                val found = dateAt(match.range.last + 1, dateRules) ?: return@let
                until = found.date
                scan.take(match.range.first..found.range.last, TokenKind.REPEAT)
                return
            }
            val match = scan.find(FOR_DURATION) ?: return
            val amount = number(match.groupValues[1]).toLong()
            forDays = when (match.groupValues[2]) {
                "day" -> amount
                "week" -> amount * 7
                else -> ChronoUnit.DAYS.between(today, today.plusMonths(amount))
            }
            scan.take(match, TokenKind.REPEAT)
        }

        // ---- Dates ------------------------------------------------------------------------------------

        /** "in 20 minutes", "in 3 days", "a week from now". */
        private fun readRelative() {
            val match = scan.find(IN_HOUR_AND_HALF) ?: scan.find(IN_AMOUNT) ?: scan.find(FROM_NOW) ?: return
            if (match.groups.size == 1) {
                setMoment(now.plusMinutes(90), match)
                return
            }
            val amount = number(match.groupValues[1])
            val unit = match.groupValues[2]
            if (unit.isShortUnit()) {
                var minutes = amount * minutesIn(unit)
                if (match.groupValues.size > 4 && match.groupValues[3].isNotEmpty()) {
                    minutes += number(match.groupValues[3]) * minutesIn(match.groupValues[4])
                }
                if (minutes > MAX_RELATIVE_MINUTES) return
                setMoment(now.plusMinutes(minutes.roundToLong()), match)
            } else {
                if (amount > MAX_RELATIVE_UNITS) return
                date = when {
                    unit.startsWith("d") -> today.plusDays(amount.roundToLong())
                    unit.startsWith("w") -> today.plusDays((amount * 7).roundToLong())
                    unit.startsWith("mo") -> today.plusMonths(amount.roundToLong())
                    else -> today.plusYears(amount.roundToLong())
                }
                scan.take(match, TokenKind.DATE)
            }
        }

        private fun setMoment(moment: LocalDateTime, match: MatchResult) {
            date = moment.toLocalDate()
            times = listOf(LocalTime.of(moment.hour, moment.minute))
            scan.take(match, TokenKind.TIME)
        }

        private fun readDate() {
            if (date != null) return
            scan.find(TONIGHT)?.let {
                date = today
                part = DayPart.TONIGHT
                scan.take(it, TokenKind.DATE)
                return
            }
            val text = scan.text
            // Earliest date in the sentence wins; at the same place the longest reading does.
            val best = dateRules.mapNotNull { rule ->
                rule.regex.findAll(text).firstNotNullOfOrNull { match -> rule.resolve(match)?.let { FoundDate(it, match.range) } }
            }.minWithOrNull(compareBy({ it.range.first }, { -it.range.last })) ?: return

            val prefix = DATE_PREFIX.find(text.substring(0, best.range.first))
            val isDeadline = prefix != null && prefix.groupValues[1] == "before"
            // "Before Friday" is only useful if the reminder comes the day before.
            date = if (isDeadline && best.date > today) best.date.minusDays(1) else best.date
            scan.take((prefix?.range?.first ?: best.range.first)..best.range.last, TokenKind.DATE)
        }

        private fun dateAt(index: Int, rules: List<DateRule>): FoundDate? {
            val text = scan.text
            return rules.mapNotNull { rule ->
                rule.regex.matchAt(text, index)?.let { match -> rule.resolve(match)?.let { FoundDate(it, match.range) } }
            }.maxByOrNull { it.range.last }
        }

        private val dateRules: List<DateRule> by lazy { calendarDateRules + relativeDateRules() }

        private val calendarDateRules: List<DateRule> by lazy {
            listOf(
                DateRule(ISO_DATE) { m -> dateOrNull(m.int(1), m.int(2), m.int(3)) },
                DateRule(DAY_THEN_MONTH) { m -> namedMonthDate(m.groupValues[2], m.int(1), m.groupValues[3]) },
                DateRule(MONTH_THEN_DAY) { m -> namedMonthDate(m.groupValues[1], m.int(2), m.groupValues[3]) },
                DateRule(NUMERIC_DATE) { m -> numericDate(m.int(1), m.int(2), m.groupValues[3]) },
                DateRule(NUMERIC_DATE_SHORT) { m -> numericDate(m.int(1), m.int(2), "") },
            )
        }

        private fun relativeDateRules(): List<DateRule> = listOf(
            DateRule(DAY_AFTER_TOMORROW) { today.plusDays(2) },
            DateRule(TOMORROW) { today.plusDays(1) },
            DateRule(TODAY) { today },
            DateRule(NEXT_WEEKEND) { monday().plusDays(12) },
            DateRule(WEEKEND_WORD) { if (today.dayOfWeek == DayOfWeek.SUNDAY) today else today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY)) },
            DateRule(NEXT_WEEK) { m ->
                val day = dayOfWeek(m.groupValues[1].ifEmpty { m.groupValues[2] }) ?: DayOfWeek.MONDAY
                monday().plusWeeks(1).with(TemporalAdjusters.nextOrSame(day))
            },
            DateRule(END_OF_WEEK) { today.with(TemporalAdjusters.nextOrSame(DayOfWeek.FRIDAY)) },
            DateRule(END_OF_MONTH) { YearMonth.from(today).atEndOfMonth() },
            DateRule(END_OF_YEAR) { LocalDate.of(today.year, 12, 31) },
            DateRule(NEXT_MONTH) { m ->
                val month = YearMonth.from(today).plusMonths(1)
                val day = m.groupValues[1].ifEmpty { "1" }.toInt()
                if (day in 1..31) month.atDay(minOf(day, month.lengthOfMonth())) else null
            },
            DateRule(NEXT_YEAR) { LocalDate.of(today.year + 1, 1, 1) },
            DateRule(NEXT_DAY) { m -> dayOfWeek(m.groupValues[1])?.let { monday().plusWeeks(1).with(TemporalAdjusters.nextOrSame(it)) } },
            DateRule(NAMED_DAY) { m -> dayOfWeek(m.groupValues[1])?.let { today.with(TemporalAdjusters.nextOrSame(it)) } },
            DateRule(ORDINAL_DAY) { m -> nextDayOfMonth(m.groupValues[1].ifEmpty { m.groupValues[2] }.toInt()) },
        )

        private fun monday(): LocalDate = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

        private fun nextDayOfMonth(day: Int): LocalDate? {
            if (day !in 1..31) return null
            return generateSequence(YearMonth.from(today)) { it.plusMonths(1) }
                .filter { day <= it.lengthOfMonth() }.map { it.atDay(day) }.first { it >= today }
        }

        private fun namedMonthDate(monthName: String, day: Int, year: String): LocalDate? {
            val month = MONTHS.indexOf(monthName.take(3)) + 1
            if (month == 0) return null
            if (year.isNotEmpty()) return dateOrNull(year.toInt(), month, day)
            return upcoming(month, day)
        }

        private fun numericDate(first: Int, second: Int, year: String): LocalDate? {
            val swap = if (first > 12) false else if (second > 12) true else !dayFirst
            val (day, month) = if (swap) second to first else first to second
            if (year.isEmpty()) return upcoming(month, day)
            return dateOrNull(if (year.length == 2) 2000 + year.toInt() else year.toInt(), month, day)
        }

        /** This year's date, or the next year in which it lies ahead (or, for 29 February, exists). */
        private fun upcoming(month: Int, day: Int): LocalDate? =
            (0..8).firstNotNullOfOrNull { ahead -> dateOrNull(today.year + ahead, month, day)?.takeIf { it >= today } }

        private fun dateOrNull(year: Int, month: Int, day: Int): LocalDate? =
            try { LocalDate.of(year, month, day) } catch (_: DateTimeException) { null }

        // ---- Times ------------------------------------------------------------------------------------

        private var clocks: List<Clock> = emptyList()

        private fun readTimes() {
            if (times.isNotEmpty()) return
            readSpokenTime()?.let { return }
            readTimeRange()?.let { return }
            val match = scan.find(AT_TIMES) ?: scan.find(CLOCK_LIST) ?: scan.find(LEADING_AT) ?: return
            val found = CLOCK_ITEM.findAll(match.groupValues[1]).mapNotNull { clock(it.value) }.toList()
            if (found.isEmpty()) return
            clocks = inheritMeridiem(found)
            scan.take(match, TokenKind.TIME)
        }

        /** "half past 7", "quarter to nine pm". */
        private fun readSpokenTime(): Unit? {
            val match = scan.find(SPOKEN_TIME) ?: return null
            val offset = when (val word = match.groupValues[1]) {
                "half" -> 30
                "quarter", "a quarter" -> 15
                else -> number(word).toInt()
            }
            val hour = number(match.groupValues[3]).toInt()
            if (hour !in 1..12 || offset !in 1..59) return null
            val minutes = hour * 60 + if (match.groupValues[2] == "to") -offset else offset
            clocks = listOf(Clock(minutes / 60, minutes % 60, meridiem(match.groupValues[4]), isExact = false))
            scan.take(match, TokenKind.TIME)
            return Unit
        }

        /** "3 to 5pm": the reminder is for the start, the end is worth keeping as a detail. */
        private fun readTimeRange(): Unit? {
            val match = scan.find(TIME_RANGE) ?: return null
            var start = clock(match.groupValues[1]) ?: return null
            val end = clock(match.groupValues[2]) ?: return null
            if (start.meridiem == null && end.meridiem == null && !(start.isExact && end.isExact) && !match.value.trimStart().startsWith("from")) return null
            if (start.meridiem == null) start = inheritMeridiem(listOf(start, end)).first()
            clocks = listOf(start)
            description = "Until " + formatClock(end)
            scan.take(match, TokenKind.TIME)
            return Unit
        }

        private fun formatClock(clock: Clock): String {
            val minutes = clock.minute.toString().padStart(2, '0')
            return if (clock.meridiem == null) "${clock.hour}:$minutes" else "${clock.hour}:$minutes ${clock.meridiem}"
        }

        /** In "7 and 9 pm" the 7 is PM too, but in "10 and 2 pm" the 10 has to be AM. */
        private fun inheritMeridiem(clocks: List<Clock>): List<Clock> {
            val result = clocks.toMutableList()
            for (i in result.lastIndex - 1 downTo 0) {
                val next = result[i + 1]
                if (result[i].meridiem != null || result[i].isExact || next.meridiem == null) continue
                val fits = result[i].hour % 12 * 60 + result[i].minute < next.hour % 12 * 60 + next.minute
                result[i] = result[i].copy(meridiem = if (fits) next.meridiem else next.meridiem.other())
            }
            return result
        }

        private fun readDayPart() {
            val match = scan.find(DAY_PART) ?: return
            val found = DayPart.of(match.groupValues[1]) ?: return
            if (part == null) part = found
            scan.take(match, TokenKind.TIME)
        }

        // ---- Putting it together ----------------------------------------------------------------------

        private fun settle() {
            if (clocks.isNotEmpty()) times = clocks.map(::resolve).distinct().sorted()
            if (times.isEmpty()) part?.let { times = listOf(it.time) }

            repeat = repeat?.let(::settleRepeat)

            if (date == null) {
                date = when {
                    repeat != null -> firstRepeatDate(repeat!!)
                    times.isNotEmpty() -> if (times.any { today.atTime(it).isAfter(now) }) today else today.plusDays(1)
                    leads.isNotEmpty() -> null
                    else -> null
                }
            }
            // "Midnight tonight" is the start of tomorrow.
            if (part == DayPart.TONIGHT && times == listOf(LocalTime.MIDNIGHT)) date = date?.plusDays(1)

            repeat = repeat?.let { rule ->
                val end = until ?: forDays?.let { days -> date!!.plusDays(days - 1) }
                if (end != null && end >= date) rule.copy(until = end) else rule
            }
            // Times that already passed today would make a one-off task overdue the moment it is created.
            if (repeat == null && date == today && times.size > 1) {
                times.filter { today.atTime(it).isAfter(now) }.takeIf { it.isNotEmpty() }?.let { times = it }
            }
        }

        private fun settleRepeat(rule: Recurrence): Recurrence {
            // "Every week" with a date takes its weekday from that date.
            val anchor = date
            return if (rule.unit == RepeatUnit.WEEK && rule.daysOfWeek.isEmpty() && anchor != null) {
                rule.copy(daysOfWeek = setOf(anchor.dayOfWeek))
            } else {
                rule
            }
        }

        private fun firstRepeatDate(rule: Recurrence): LocalDate {
            val lastToday = times.maxOrNull()
            val from = if (lastToday != null && !today.atTime(lastToday).isAfter(now)) today.plusDays(1) else today
            if (rule.unit != RepeatUnit.WEEK || rule.daysOfWeek.isEmpty()) return from
            val everyWeek = Schedule(from, times, rule.copy(interval = 1, until = null))
            return ScheduleEngine.nextDate(everyWeek, from) ?: from
        }

        private fun resolve(clock: Clock): LocalTime {
            val hour = clock.hour
            if (clock.meridiem != null || clock.isExact || hour > 12 || hour == 0) return clock.resolve(clock.meridiem, preferMorning = false)
            return when (part) {
                DayPart.MORNING, DayPart.EARLY -> clock.resolve(Meridiem.AM, false)
                DayPart.AFTERNOON, DayPart.EVENING, DayPart.TONIGHT, DayPart.LUNCH -> clock.resolve(Meridiem.PM, false)
                DayPart.NIGHT -> clock.resolve(if (hour == 12 || hour in 1..4) Meridiem.AM else Meridiem.PM, false)
                null -> {
                    val isToday = (date == null && repeat == null) || date == today
                    val morning = clock.resolve(Meridiem.AM, false)
                    val evening = clock.resolve(Meridiem.PM, false)
                    val upcoming = listOf(morning, evening).filter { today.atTime(it).isAfter(now) }.minOrNull()
                    // For today, the next time the clock shows this; otherwise 1-6 is PM and 7-11 is AM.
                    if (isToday && upcoming != null) upcoming else if (hour == 12 || hour in 1..6) evening else morning
                }
            }
        }
    }

    // ---- Vocabulary -----------------------------------------------------------------------------------

    private enum class Meridiem {
        AM, PM;

        fun other() = if (this == AM) PM else AM
    }

    /** A time as written. [isExact] marks 24-hour notation such as 19:30 or 07:00, which needs no guessing. */
    private data class Clock(val hour: Int, val minute: Int, val meridiem: Meridiem?, val isExact: Boolean) {
        fun resolve(using: Meridiem?, preferMorning: Boolean): LocalTime {
            val actual = when {
                using == Meridiem.PM -> if (hour < 12) hour + 12 else hour
                using == Meridiem.AM -> if (hour == 12) 0 else hour
                isExact || preferMorning || hour > 6 || hour == 0 -> hour
                else -> hour + 12
            }
            return LocalTime.of(actual % 24, minute)
        }
    }

    private enum class DayPart(val time: LocalTime) {
        EARLY(LocalTime.of(7, 0)),
        MORNING(LocalTime.of(9, 0)),
        LUNCH(LocalTime.of(12, 30)),
        AFTERNOON(LocalTime.of(15, 0)),
        EVENING(LocalTime.of(19, 0)),
        TONIGHT(LocalTime.of(20, 0)),
        NIGHT(LocalTime.of(21, 0));

        companion object {
            fun of(word: String): DayPart? = when {
                word.contains("early") -> EARLY
                word.contains("morning") -> MORNING
                word.contains("lunch") -> LUNCH
                word.contains("afternoon") -> AFTERNOON
                word.contains("evening") -> EVENING
                word.contains("night") || word.contains("bed") -> NIGHT
                else -> null
            }
        }
    }

    private class DateRule(val regex: Regex, val resolve: (MatchResult) -> LocalDate?)
    private class FoundDate(val date: LocalDate, val range: IntRange)

    /** The input, minus what has been understood so far. All positions refer to the original string. */
    private class Scan(private val source: String) {
        private val chars = CharArray(source.length) { normalise(source[it]) }
        private val removed = BooleanArray(source.length)
        val tokens = mutableListOf<CaptureToken>()
        val text: String get() = String(chars)

        private fun normalise(char: Char): Char = when (char) {
            '\u2019', '\u2018' -> '\''
            '\u00A0', '\t', '\n', '\r' -> ' '
            '\u2013', '\u2014' -> '-'
            else -> char.lowercaseChar()
        }

        fun find(regex: Regex): MatchResult? = regex.find(text)

        fun take(match: MatchResult, kind: TokenKind, keepInTitle: Boolean = false) = take(match.range, kind, keepInTitle)

        fun take(range: IntRange, kind: TokenKind, keepInTitle: Boolean = false) {
            var start = range.first
            var end = range.last
            while (start < end && chars[start] == ' ') start++
            while (end > start && chars[end] == ' ') end--
            for (i in start..end) {
                chars[i] = MASK
                removed[i] = !keepInTitle
            }
            tokens += CaptureToken(start, end + 1, kind)
        }

        /** Text in quotes is taken literally: `Watch "Friday Night Lights"`. */
        fun protectQuotes() {
            for (match in QUOTED.findAll(text)) match.range.forEach { chars[it] = MASK }
        }

        /** Whether nothing of the title is left on at least one side of [range]. */
        fun isAtEdge(range: IntRange): Boolean {
            fun isTitle(index: Int) = !removed[index] && source[index].isLetterOrDigit()
            return (0 until range.first).none(::isTitle) || (range.last + 1 until source.length).none(::isTitle)
        }

        fun drop(range: IntRange) = range.forEach { removed[it] = true }

        /** What is left of the original text, with [MASK] standing in for each removed part. */
        fun remainder(): String = buildString {
            source.forEachIndexed { i, char ->
                if (!removed[i]) append(char) else if (isEmpty() || last() != MASK) append(MASK)
            }
        }
    }

    private companion object {
        const val MASK = '\u0001'
        const val MAX_TIMES_PER_DAY = 24
        const val MAX_RELATIVE_MINUTES = 60.0 * 24 * 365
        const val MAX_RELATIVE_UNITS = 1000.0

        val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
        val DAY_KEYS = listOf("mon", "tue", "wed", "thu", "fri", "sat", "sun")

        val SPREAD_OVER_DAY = mapOf(
            1 to listOf(LocalTime.of(9, 0)),
            2 to listOf(LocalTime.of(9, 0), LocalTime.of(21, 0)),
            3 to listOf(LocalTime.of(8, 0), LocalTime.of(14, 0), LocalTime.of(20, 0)),
            4 to listOf(LocalTime.of(8, 0), LocalTime.of(12, 0), LocalTime.of(16, 0), LocalTime.of(20, 0)),
            5 to listOf(8, 11, 14, 17, 20).map { LocalTime.of(it, 0) },
            6 to listOf(8, 10, 13, 15, 18, 20).map { LocalTime.of(it, 0) },
        )

        val NUMBER_WORDS = mapOf(
            "a" to 1.0, "an" to 1.0, "one" to 1.0, "two" to 2.0, "three" to 3.0, "four" to 4.0, "five" to 5.0,
            "six" to 6.0, "seven" to 7.0, "eight" to 8.0, "nine" to 9.0, "ten" to 10.0, "eleven" to 11.0,
            "twelve" to 12.0, "fifteen" to 15.0, "twenty" to 20.0, "thirty" to 30.0, "forty" to 40.0,
            "forty-five" to 45.0, "fifty" to 50.0,
        )

        // Building blocks. Written out rather than clever, because this is what users notice when it fails.
        const val NUM = """\d+(?:\.\d+)?|half an?|a couple(?: of)?|a few|forty-five|fifteen|twenty|thirty|forty|fifty|eleven|twelve|one|two|three|four|five|six|seven|eight|nine|ten|an?"""
        const val SHORT_UNIT = """minutes?|mins?|m|hours?|hrs?|h"""
        const val LONG_UNIT = """days?|weeks?|wks?|months?|years?|yrs?"""
        const val MONTH = """jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sept?(?:ember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?"""
        const val FULL_DAY = """monday|tuesday|wednesday|thursday|friday|saturday|sunday"""
        const val SHORT_DAY = """mon|tues?|weds?|thurs?|thu|fri|sat|sun"""
        const val ANY_DAY = """(?:$FULL_DAY|$SHORT_DAY)"""
        const val DAY_JOIN = """\s*(?:,\s*and\b|,|\band\b|&|\+|/)\s*(?:on\s+)?"""
        const val DAY_LIST = """$ANY_DAY(?:s)?\b(?:$DAY_JOIN$ANY_DAY(?:s)?\b)*"""
        const val EVERY = """(?:every|each)"""
        const val NTH_INTERVAL = """other|alternate|second|2nd|third|3rd|fourth|4th|\d{1,3}|two|three|four|five|six|seven|eight|nine|ten"""

        /** What may sensibly follow a short day or a bare number, so "sun cream" and "7 wonders" are left alone. */
        const val FOLLOW = """(?=\s*(?:$|[,.!?;&@#)\-\u0001]|\d|(?:at|and|or|on|in the|by|from|for|until|till|every|each|starting|early|morning|afternoon|evening|night|noon|midnight|today|tomorrow|tonight|next|this|with|to|please)\b|$ANY_DAY\b))"""

        const val MERIDIEM = """a\.?m\b\.?|p\.?m\b\.?"""
        const val CLOCK = """(?:[01]?\d|2[0-3])(?:[:.][0-5]\d)?\s*(?:$MERIDIEM)|(?:[01]?\d|2[0-3]):[0-5]\d\b|(?:\bnoon|\bmidday|\bmidnight)\b"""
        const val BARE = """(?:[01]?\d|2[0-3])(?:[:.][0-5]\d)?(?:\s*o'?\s?clock)?"""
        const val TIME_JOIN = """\s*(?:,\s*and\b|,|\band\b|&)\s*(?:at\s+)?"""

        val QUOTED = Regex(""""[^"]+"""")
        val TAG = Regex("""(?<=^|\s)#([\p{L}\p{N}]+)""")

        const val IT_IS = """(?:\b(?:it'?s|it is|this is|that's)\s+)?"""
        const val WITH = """(?:\b(?:with|as|it'?s|it is|this is)\s+(?:a\s+)?)?"""

        val PRIORITY_MARKS = listOf(
            Regex("""(?<=^|\s)!urgent\b|!{3,}|(?<=^|\s)p1\b""") to Priority.URGENT,
            Regex("""(?<=^|\s)!high\b|!!|(?<=^|\s)!(?=\s|$)|(?<=^|\s)p2\b""") to Priority.HIGH,
            Regex("""(?<=^|\s)!(?:medium|med)\b|(?<=^|\s)p3\b""") to Priority.MEDIUM,
            Regex("""(?<=^|\s)!low\b|(?<=^|\s)p4\b""") to Priority.LOW,
        )
        val PRIORITY_WORDS = listOf(
            Regex("""$IT_IS\b(?:not urgent|no rush)\b|$WITH\blow[ -]priority\b|\b(?:priority:? low|whenever (?:i can|possible))\b""") to Priority.LOW,
            Regex("""$WITH\b(?:medium|normal)[ -]priority\b|\bpriority:? medium\b""") to Priority.MEDIUM,
            Regex("""$WITH\b(?:top|highest)[ -]priority\b|$IT_IS\b(?:very |really )?(?:urgent(?:ly)?|critical)\b|\basap\b|\bemergency\b""") to Priority.URGENT,
            Regex("""$WITH\bhigh[ -]priority\b|\bpriority:? high\b|$IT_IS\b(?:very |really )?important\b""") to Priority.HIGH,
        )

        val LEAD = Regex(
            """(?:[,;]?\s*(?:\band\s+)?\b(?:remind|alert|notify|nudge|warn|ping)\s+me\s+(?:about it\s+)?)?(?<![\w.])($NUM)[\s-]?($SHORT_UNIT|$LONG_UNIT)\s+(?:before(?:hand)?|early|earlier|in advance|ahead|prior)\b(?:\s+(?:of\s+)?(?:it|that|time))?""",
        )

        val TIMES_A_DAY = Regex("""\b(once|twice|thrice|(?:[2-6]|two|three|four|five|six)(?:x| times)) (?:a|per|every|each) day\b""")
        val EVERY_HOURS = Regex("""\b(?:$EVERY\s+(?:($NUM)\s*)?(hours?|hrs?|h|minutes?|mins?)\b)|\bhourly\b""")
        val BETWEEN = Regex("""\b(?:from|between)\s+($CLOCK|$BARE)\s*(?:to|until|till|and|-)\s*($CLOCK|$BARE)""")

        const val ORDINAL_WORD = """first|second|third|fourth|last|1st|2nd|3rd|4th"""
        const val OF_MONTH = """\s+(?:of|in)\s+(?:the|$EVERY|a)\s+month"""
        val MONTHLY_WEEKDAY_EVERY = Regex("""\b(?:$EVERY|monthly on|$EVERY month on)\s+(?:the\s+)?(first|1st|third|3rd|fourth|4th|last|second(?=\s+\w+$OF_MONTH)|2nd(?=\s+\w+$OF_MONTH))\s+($ANY_DAY)\b(?:$OF_MONTH)?""")
        val MONTHLY_WEEKDAY_OF = Regex("""\b(?:on\s+)?(?:the\s+)?($ORDINAL_WORD)\s+($ANY_DAY)\s+of\s+$EVERY\s+month\b""")
        val MONTHLY_LAST_DAY = Regex("""\b(?:(?:on\s+)?(?:the\s+)?(?:last day|end)\s+of\s+(?:$EVERY|the)\s+month\s+$EVERY month|(?:on\s+|at\s+)?(?:the\s+)?(?:last day|end)\s+of\s+$EVERY\s+month|(?:$EVERY month|monthly)\s+on\s+the\s+last\s+day)\b""")
        val MONTHLY_ON_DAY = Regex("""\b(?:$EVERY month|monthly)\s+on\s+(?:the\s+)?(\d{1,2})(?:st|nd|rd|th)?\b""")
        val DAY_OF_EVERY_MONTH = Regex("""\b(?:$EVERY\s+|on\s+)?(?:the\s+)?(\d{1,2})(?:st|nd|rd|th)\s+(?:day\s+)?of\s+(?:$EVERY|the)\s+month\b""")
        val YEARLY_PREFIX = Regex("""\b(?:$EVERY\s+year\s+on|yearly\s+on|annually\s+on|$EVERY)\s+(?=(?:the\s+)?\d{1,2}(?:st|nd|rd|th)?(?:\s+of)?\s+(?:$MONTH)\b|(?:$MONTH)\s+\d)""")

        val EVERY_DAY_EXCEPT = Regex("""\b(?:$EVERY\s?day|daily)\s+(?:except|but|apart from)\s+(?:for\s+|on\s+)?(weekends?|$DAY_LIST)""")
        val WEEKDAY_GROUP = Regex("""\b(?:(?:$EVERY|on)\s+(?:week\s?days?|work(?:ing)?\s?days?|weekends?)|weekdays|weekends)\b""")
        val EVERY_NAMED_DAYS = Regex("""\b$EVERY\s+(?:($NTH_INTERVAL)\s+)?(?:weeks?\s+on\s+)?($DAY_LIST)""")
        val PLURAL_DAYS = Regex("""\b(?:on\s+)?((?:mondays|tuesdays|wednesdays|thursdays|fridays|saturdays|sundays)(?:$DAY_JOIN$ANY_DAY(?:s)?\b)*)""")
        val EVERY_UNIT = Regex("""\b$EVERY\s+(?:(?:single\s+)|($NTH_INTERVAL)\s+)?(day|week|fortnight|month|quarter|year)s?\b(?:\s+on\s+($DAY_LIST))?""")
        val EVERY_DAY_PART = Regex("""\b(?:$EVERY\s+((?:early\s+)?morning|afternoon|evening|night)|nightly)\b""")
        val ADVERB = Regex("""\b(daily|everyday|weekly|biweekly|bi-weekly|fortnightly|monthly|quarterly|yearly|annually)\b(?:\s+on\s+($DAY_LIST))?$FOLLOW""")
        val LEADING_ADVERB = Regex("""^\s*(daily|weekly|biweekly|bi-weekly|fortnightly|monthly|quarterly|yearly)\b""")

        val UNTIL = Regex("""\b(?:until|till|til|through|up to|ending(?: on)?)\s+(?:the\s+(?=\d))?""")
        val FOR_DURATION = Regex("""\bfor\s+(?:the next\s+)?($NUM)\s+(day|week|month)s?\b""")

        val IN_HOUR_AND_HALF = Regex("""\b(?:in|after)\s+(?:an?|one|1)\s+hour\s+and\s+a\s+half\b""")
        val IN_AMOUNT = Regex("""\b(?:in|after)\s+(?:about\s+|around\s+)?($NUM)\s*($SHORT_UNIT|$LONG_UNIT)\b(?:\s*(?:and\s+)?($NUM)\s*($SHORT_UNIT)\b)?""")
        val FROM_NOW = Regex("""\b($NUM)\s*($SHORT_UNIT|$LONG_UNIT)\s+from\s+(?:now|today)\b""")

        val DATE_PREFIX = Regex("""\b(on|by|before|for|due|due on|due by|from|starting|starting on|starting from|beginning|as of)\s+(?:the\s+)?$""")
        val TONIGHT = Regex("""\b(?:later\s+)?(?:tonight|tonite)\b""")
        val DAY_AFTER_TOMORROW = Regex("""\b(?:the\s+)?day\s+after\s+tomorrow\b""")
        val TOMORROW = Regex("""\b(?:tomorrow|tommorow|tomorow|tommorrow|tmrw|tmr|2moro)\b""")
        val TODAY = Regex("""\b(?:later\s+)?today\b""")
        val NEXT_WEEKEND = Regex("""\bnext\s+weekend\b""")
        val WEEKEND_WORD = Regex("""\b(?:(?:this|the)\s+)?weekend\b""")
        val NEXT_WEEK = Regex("""\bnext\s+week(?:\s+(?:on\s+)?($ANY_DAY)\b)?|\b($ANY_DAY)\s+next\s+week\b""")
        val END_OF_WEEK = Regex("""\b(?:(?:the\s+)?end\s+of\s+(?:the\s+|this\s+)?week|eow|(?:later\s+)?this\s+week)\b""")
        val END_OF_MONTH = Regex("""\b(?:(?:the\s+)?end\s+of\s+(?:the\s+|this\s+)?month|eom)\b""")
        val END_OF_YEAR = Regex("""\b(?:the\s+)?end\s+of\s+(?:the\s+|this\s+)?year\b""")
        val NEXT_MONTH = Regex("""\bnext\s+month(?:\s+on\s+the\s+(\d{1,2})(?:st|nd|rd|th)?)?\b""")
        val NEXT_YEAR = Regex("""\bnext\s+year\b""")
        val NEXT_DAY = Regex("""\bnext\s+($ANY_DAY)\b""")
        val NAMED_DAY = Regex("""\b(?:(?:this|coming|this coming)\s+)?($FULL_DAY|(?:$SHORT_DAY)\b$FOLLOW)\b""")
        val ISO_DATE = Regex("""\b(\d{4})-(\d{1,2})-(\d{1,2})\b""")
        val DAY_THEN_MONTH = Regex("""\b(\d{1,2})(?:st|nd|rd|th)?(?:\s+of)?\s+($MONTH)\b(?:,?\s+(\d{4})\b)?""")
        val MONTH_THEN_DAY = Regex("""\b($MONTH)\s+(?:the\s+)?(\d{1,2})(?:st|nd|rd|th)?\b(?![:.]\d|\s*(?:am|pm)\b)(?:,?\s+(\d{4})\b)?""")
        val NUMERIC_DATE = Regex("""\b(\d{1,2})[/.](\d{1,2})[/.](\d{4}|\d{2})\b""")
        val NUMERIC_DATE_SHORT = Regex("""(?<=\b(?:on|by|due|until|before|from)\s)(\d{1,2})/(\d{1,2})\b(?!/)""")
        val ORDINAL_DAY = Regex("""(?<=\b(?:on|by|due|until|before|from|for)\s)(?:the\s+)?(\d{1,2})(?:st|nd|rd|th)\b|\bthe\s+(\d{1,2})(?:st|nd|rd|th)\b$FOLLOW""")

        const val AT = """(?:\b(?:at|by|around|from)\s+|@\s*)(?:about\s+|around\s+)?"""
        val AT_TIMES = Regex("""$AT((?:$CLOCK|$BARE)(?:$TIME_JOIN(?:$CLOCK|$BARE))*)$FOLLOW""")
        val CLOCK_LIST = Regex("""(?<![\d:/.\-])\b((?:(?:$BARE)$TIME_JOIN)*(?:$CLOCK)(?:$TIME_JOIN(?:$CLOCK))*)""")
        /** "At 7 call mom": a bare number is only trusted before other words at the very start. */
        val LEADING_AT = Regex("""^\s*at\s+($BARE)(?=\s)""")
        val CLOCK_ITEM = Regex("""$CLOCK|$BARE""")
        val TIME_RANGE = Regex("""(?:\b(?:from|between|at)\s+)?(?<![\d:/.\-])\b($CLOCK|$BARE)\s*(?:-|\bto\b|\buntil\b|\btill\b)\s*($CLOCK|$BARE)$FOLLOW""")
        val SPOKEN_TIME = Regex("""(?:\b(?:at|by|around)\s+)?\b(half|(?:a )?quarter|five|ten|twenty|5|10|20|25)\s+(past|to)\s+(\d{1,2}|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve)\b\s*($MERIDIEM)?""")
        val DAY_PART = Regex("""\b(?:(?:in|during)\s+the\s+|this\s+|at\s+|by\s+|before\s+)?((?:early\s+)?mornings?|lunch\s?time|(?<=at )lunch|afternoons?|evenings?|nights?|(?<=before )bed|bedtime)\b$FOLLOW""")

        val FILLER = Regex(
            """^(?:hey\s+|ok(?:ay)?\s+|nudge[,:]?\s+(?=remind|to\b|me\b)|please\s+|can you\s+|could you\s+|kindly\s+|to\s+|remind me again\s+|remind me(?:\s+(?:to|about|that|of))?\s+|remember(?:\s+to)?\s+|(?:do not|don'?t)\s+(?:let me\s+)?forget(?:\s+(?:to|about))?\s+|(?:i\s+)?(?:need|have|want|got|gotta)\s+to\s+|i\s+(?:must|should)\s+|make sure\s+(?:i\s+|to\s+)?|(?:set|add|create|make)\s+(?:a\s+|an\s+)?(?:new\s+)?(?:reminder|alarm|task|to-?do)(?:\s+(?:to|for|about))?\s+|(?:reminder|task|to-?do|note to self)\s*:\s*)""",
            RegexOption.IGNORE_CASE,
        )
        val TRAILING_FILLER = Regex("""[\s,]+(?:please|thanks|thank you)[\s.!]*$""", RegexOption.IGNORE_CASE)
        val JOIN_BETWEEN_MASKS = Regex("""$MASK\s*(?:(?:,|&|-|and|at|on|by|from|for|in|starting|due)\s*)*$MASK""", RegexOption.IGNORE_CASE)
        val JOIN_AT_END = Regex("""\s*(?:,|&|:|;|-|\band|\bat|\bon|\bby|\bfrom|\bfor|\bstarting|\bdue)\s*$MASK\s*[.!?]*\s*$""", RegexOption.IGNORE_CASE)
        val JOIN_AT_START = Regex("""^\s*$MASK\s*(?:,|&|:|;|-|and\b|to\b|then\b)\s*""", RegexOption.IGNORE_CASE)

        fun LocalTime.toMinutes() = hour * 60 + minute
        fun MatchResult.int(group: Int) = groupValues[group].toInt()
        fun String.isShortUnit() = startsWith("h") || (startsWith("m") && !startsWith("mo"))

        fun number(word: String): Double = word.toDoubleOrNull() ?: NUMBER_WORDS[word] ?: when {
            word.startsWith("half") -> 0.5
            word.startsWith("a couple") -> 2.0
            word.startsWith("a few") -> 3.0
            else -> 1.0
        }

        fun minutesIn(unit: String): Double = when {
            unit.startsWith("h") -> 60.0
            unit.startsWith("mo") -> 30 * 1440.0
            unit.startsWith("m") -> 1.0
            unit.startsWith("d") -> 1440.0
            unit.startsWith("w") -> 7 * 1440.0
            else -> 365 * 1440.0
        }

        fun ordinalNumber(word: String): Int? = when (word) {
            "first", "1st" -> 1
            "second", "2nd" -> 2
            "third", "3rd" -> 3
            "fourth", "4th" -> 4
            else -> null
        }

        fun intervalOf(word: String): Int = when (word) {
            "" -> 1
            "other", "alternate" -> 2
            else -> (ordinalNumber(word) ?: number(word).toInt()).coerceIn(1, 365)
        }

        fun dayOfWeek(word: String): DayOfWeek? {
            val index = DAY_KEYS.indexOf(word.take(3))
            return if (index < 0) null else DayOfWeek.of(index + 1)
        }

        val DAY_IN_LIST = Regex(ANY_DAY)
        fun daysIn(list: String): Set<DayOfWeek> = DAY_IN_LIST.findAll(list).mapNotNull { dayOfWeek(it.value) }.toSet()

        fun meridiem(word: String): Meridiem? = when (word.firstOrNull()) {
            'a' -> Meridiem.AM
            'p' -> Meridiem.PM
            else -> null
        }

        private val CLOCK_PARTS = Regex("""^(\d{1,2})(?:[:.](\d{2}))?\s*($MERIDIEM)?""")

        fun clock(word: String): Clock? {
            val text = word.trim()
            if (text == "noon" || text == "midday") return Clock(12, 0, Meridiem.PM, isExact = true)
            if (text == "midnight") return Clock(12, 0, Meridiem.AM, isExact = true)
            val match = CLOCK_PARTS.find(text) ?: return null
            val hour = match.groupValues[1].toInt()
            val minute = match.groupValues[2].ifEmpty { "0" }.toInt()
            if (hour > 23 || minute > 59) return null
            val meridiem = meridiem(match.groupValues[3]).takeIf { hour in 1..12 }
            val has24HourLook = match.groupValues[2].isNotEmpty() && (hour > 12 || match.groupValues[1].startsWith("0"))
            return Clock(hour, minute, meridiem, isExact = has24HourLook || hour > 12)
        }

        fun titleOf(remainder: String): String {
            var text = remainder
            while (true) {
                val joined = JOIN_BETWEEN_MASKS.replace(text, MASK.toString())
                if (joined == text) break
                text = joined
            }
            text = JOIN_AT_END.replace(text, "")
            text = JOIN_AT_START.replace(text, "")
            text = text.replace(MASK, ' ').replace(Regex("\\s+"), " ").replace(Regex("\\s+([,.!?;:])"), "$1").trim()
            while (true) {
                val shorter = FILLER.replaceFirst(text, "").trimStart(' ', ',', ':', '-')
                if (shorter == text) break
                text = shorter
            }
            text = TRAILING_FILLER.replace(text, "")
            text = text.trim(' ', ',', ';', ':', '-', '\u2013', '\u2014').trimEnd('.')
            if (text.equals("remind me", ignoreCase = true)) return ""
            val first = text.firstOrNull() ?: return ""
            // "iPhone" and "eBay" are spelled that way on purpose.
            return if (first.isLowerCase() && text.getOrNull(1)?.isUpperCase() != true) first.uppercaseChar() + text.drop(1) else text
        }
    }
}
