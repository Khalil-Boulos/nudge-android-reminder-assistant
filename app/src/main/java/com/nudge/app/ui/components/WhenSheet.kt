package com.nudge.app.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nudge.app.ui.common.LocalFormats
import com.nudge.app.ui.theme.NudgeTheme
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

/** Picks a day and, optionally, one or more times. Common answers are one tap away. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WhenSheet(
    title: String,
    initialDate: LocalDate?,
    initialTimes: List<LocalTime>,
    now: LocalDateTime,
    onConfirm: (LocalDate?, List<LocalTime>) -> Unit,
    onDismiss: () -> Unit,
    allowNoDate: Boolean = true,
    allowSeveralTimes: Boolean = true,
    withTimes: Boolean = true,
) {
    val formats = LocalFormats.current
    val today = now.toLocalDate()
    var date by remember { mutableStateOf(initialDate ?: today) }
    var times by remember { mutableStateOf(initialTimes) }
    var month by remember { mutableStateOf(YearMonth.from(date)) }
    var editing by remember { mutableStateOf<TimeEdit?>(null) }

    fun pick(day: LocalDate) {
        date = day
        month = YearMonth.from(day)
    }

    NudgeSheet(onDismiss, title = title) { sheet ->
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            shortcuts(today).forEach { (label, day) -> ChoiceChip(label, isSelected = date == day, onClick = { pick(day) }) }
        }
        MonthHeader(month, formats.month(month), { month = it }, Modifier.padding(start = 24.dp, end = 12.dp, top = 10.dp))
        WeekdayNames(formats, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        MonthGrid(
            month, today, selected = date, formats = formats, onSelect = ::pick,
            // Always room for six weeks, so the arrows stay where they are while leafing through the months.
            modifier = Modifier.padding(horizontal = 16.dp).heightIn(min = monthHeight(6f)), isEnabled = { it >= today },
        )
        if (withTimes) {
            Hairline(Modifier.padding(vertical = 8.dp))
            FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                times.sorted().forEach { time ->
                    ValueChip(formats.time(time), Icons.Rounded.Schedule, { editing = TimeEdit(time) }, onClear = { times = times - time })
                }
                if (times.isEmpty() || allowSeveralTimes) {
                    ValueChip(if (times.isEmpty()) "Add a time" else "Another time", Icons.Rounded.Add, { editing = TimeEdit(null) }, isSet = false)
                }
                if (times.isEmpty()) {
                    COMMON_TIMES.filter { date != today || it > now.toLocalTime() }.forEach { time ->
                        ChoiceChip(formats.time(time), isSelected = false, onClick = { times = listOf(time) })
                    }
                }
            }
        }
        SheetRow(Modifier.padding(top = 14.dp)) {
            if (allowNoDate) {
                NudgeButton("No date", { sheet.close { onDismiss(); onConfirm(null, emptyList()) } }, Modifier.weight(1f), ButtonKind.SECONDARY)
            }
            // The button spells out the choice, so there is no doubt about what is being set.
            val label = formats.day(date, today) + if (times.size == 1) ", " + formats.time(times.single()) else ""
            NudgeButton(label, { sheet.close { onDismiss(); onConfirm(date, times) } }, Modifier.weight(if (allowNoDate) 1.6f else 1f), icon = Icons.Rounded.Check)
        }
    }

    editing?.let { edit ->
        TimeDialog(
            edit.replacing ?: suggestTime(date, times, now), formats.is24Hour,
            onConfirm = { time -> times = (if (edit.replacing != null) times - edit.replacing else times).plus(time).distinct().sorted() },
            onDismiss = { editing = null },
        )
    }
}

private class TimeEdit(val replacing: LocalTime?)

/** Month name with arrows, shared by every calendar in the app. */
@Composable
fun MonthHeader(month: YearMonth, label: String, onChange: (YearMonth) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(label, style = MaterialTheme.typography.titleMedium, color = NudgeTheme.colors.ink) }
        RoundIconButton(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Previous month", { onChange(month.minusMonths(1)) })
        RoundIconButton(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Next month", { onChange(month.plusMonths(1)) })
    }
}

private fun shortcuts(today: LocalDate): List<Pair<String, LocalDate>> = listOf(
    "Today" to today,
    "Tomorrow" to today.plusDays(1),
    "Weekend" to today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY)),
    "Next week" to today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)),
    "In a month" to today.plusMonths(1),
).distinctBy { it.second }

private val COMMON_TIMES = listOf(9, 12, 15, 18, 20).map { LocalTime.of(it, 0) }

/** The next full hour today, otherwise nine in the morning; an hour after the last time when adding another. */
private fun suggestTime(date: LocalDate, times: List<LocalTime>, now: LocalDateTime): LocalTime {
    times.maxOrNull()?.let { return if (it.hour < 23) it.plusHours(1) else it }
    return if (date == now.toLocalDate() && now.hour < 23) LocalTime.of(now.hour + 1, 0) else LocalTime.of(9, 0)
}
