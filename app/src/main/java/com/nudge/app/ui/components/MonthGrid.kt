package com.nudge.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nudge.app.domain.format.Formats
import com.nudge.app.ui.theme.NudgeTheme
import com.nudge.app.ui.theme.tabular
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle

/** What a day holds, reduced to what fits under its number. */
data class DayMarks(val open: Int = 0, val needsAttention: Boolean = false, val closed: Int = 0) {
    companion object { val None = DayMarks() }
}

/** The whole weeks that a month touches: four, five or six of them. */
fun monthWeeks(month: YearMonth, formats: Formats): List<List<LocalDate>> {
    val first = month.atDay(1)
    val lead = (first.dayOfWeek.value - formats.weekStart.value + 7) % 7
    val weeks = (lead + month.lengthOfMonth() + 6) / 7
    return List(weeks) { week -> List(7) { day -> first.plusDays(week * 7L + day - lead) } }
}

private val WeekHeight = 48.dp

/** How tall [MonthGrid] is without its weekday names. */
fun monthHeight(weeks: Float): Dp = WeekHeight * weeks

@Composable
fun WeekdayNames(formats: Formats, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth()) {
        repeat(7) { day ->
            Text(
                formats.weekday(formats.weekStart.plus(day.toLong()), TextStyle.NARROW), style = MaterialTheme.typography.labelMedium, color = NudgeTheme.colors.inkSecondary,
                textAlign = TextAlign.Center, modifier = Modifier.weight(1f).clearAndSetSemantics { },
            )
        }
    }
}

@Composable
fun MonthGrid(
    month: YearMonth,
    today: LocalDate,
    selected: LocalDate?,
    formats: Formats,
    onSelect: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    marks: (LocalDate) -> DayMarks = { DayMarks.None },
    isEnabled: (LocalDate) -> Boolean = { true },
) {
    val weeks = remember(month, formats.weekStart) { monthWeeks(month, formats) }
    Column(modifier.fillMaxWidth()) {
        weeks.forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { date ->
                    DayCell(
                        date, isInMonth = YearMonth.from(date) == month, isToday = date == today, isSelected = date == selected,
                        isEnabled = isEnabled(date), marks = marks(date), description = dayDescription(date, today, marks(date), formats),
                        onSelect = { onSelect(date) }, modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

private fun dayDescription(date: LocalDate, today: LocalDate, marks: DayMarks, formats: Formats): String = buildString {
    if (date == today) append("Today, ")
    append(formats.longDay(date))
    if (marks.open > 0) append(", ${Formats.plural(marks.open, "task")}")
    if (marks.needsAttention) append(", needs attention")
    if (marks.closed > 0) append(", ${marks.closed} done")
}

@Composable
private fun DayCell(
    date: LocalDate, isInMonth: Boolean, isToday: Boolean, isSelected: Boolean, isEnabled: Boolean, marks: DayMarks,
    description: String, onSelect: () -> Unit, modifier: Modifier,
) {
    val colors = NudgeTheme.colors
    val text = when {
        isSelected -> MaterialTheme.colorScheme.onPrimary
        !isEnabled || !isInMonth -> colors.inkFaint
        isToday -> colors.signalText
        else -> colors.ink
    }
    Column(
        modifier.clip(RoundedCornerShape(14.dp))
            .selectable(isSelected, enabled = isEnabled, role = Role.Button, onClick = onSelect)
            .clearAndSetSemantics {
                contentDescription = description
                selected = isSelected
                role = Role.Button
                onClick { onSelect(); true }
            }
            .height(WeekHeight).padding(top = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(34.dp).clip(CircleShape).background(if (isSelected) colors.ink else Color.Transparent)
                .then(if (isToday && !isSelected) Modifier.border(1.5.dp, colors.signal, CircleShape) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                date.dayOfMonth.toString(), color = text,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (isToday || isSelected) FontWeight.SemiBold else FontWeight.Medium).tabular(),
            )
        }
        Spacer(Modifier.height(3.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            val fade = if (isInMonth) 1f else 0.4f
            repeat(marks.open.coerceAtMost(3)) { i ->
                Dot((if (i == 0 && marks.needsAttention) colors.signal else colors.ink).copy(alpha = fade), size = 5.dp)
            }
            if (marks.open == 0 && marks.closed > 0) Dot(colors.done.copy(alpha = fade), size = 5.dp)
        }
    }
}
