package com.nudge.app.ui.tasks

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nudge.app.domain.format.Formats
import com.nudge.app.domain.format.ReminderText
import com.nudge.app.domain.model.MonthlyMode
import com.nudge.app.domain.model.Recurrence
import com.nudge.app.domain.model.RepeatUnit
import com.nudge.app.domain.schedule.ScheduleEngine
import com.nudge.app.ui.common.LocalFormats
import com.nudge.app.ui.components.ButtonKind
import com.nudge.app.ui.components.ChoiceChip
import com.nudge.app.ui.components.DurationDialog
import com.nudge.app.ui.components.Hairline
import com.nudge.app.ui.components.NudgeButton
import com.nudge.app.ui.components.NudgeSheet
import com.nudge.app.ui.components.NumberField
import com.nudge.app.ui.components.OptionRow
import com.nudge.app.ui.components.SegmentedChoice
import com.nudge.app.ui.components.SheetRow
import com.nudge.app.ui.components.WhenSheet
import com.nudge.app.ui.theme.NudgeTheme
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.TextStyle

/** Repeat rules: the usual ones with one tap, everything else under "Custom". */
@Composable
fun RepeatSheet(current: Recurrence?, start: LocalDate, now: LocalDateTime, onConfirm: (Recurrence?) -> Unit, onDismiss: () -> Unit) {
    val formats = LocalFormats.current
    val presets = remember(start) {
        listOf(Recurrence.daily(), Recurrence.weekly(*Recurrence.WEEKDAYS.toTypedArray()), Recurrence.weekly(start.dayOfWeek), Recurrence.monthly(), Recurrence.yearly())
    }
    val isPreset = current == null || presets.any { it.meansSameAs(current, start) }
    var isCustom by remember { mutableStateOf(!isPreset) }

    NudgeSheet(onDismiss, title = "Repeat") { sheet ->
        Column(Modifier.animateContentSize()) {
            fun choose(rule: Recurrence?) = sheet.close { onDismiss(); onConfirm(rule) }
            if (isCustom) {
                CustomRepeat(current ?: Recurrence.weekly(start.dayOfWeek), start, now, onConfirm = ::choose, onBack = { isCustom = false })
            } else {
                OptionRow("Doesn\u2019t repeat", current == null, { choose(null) })
                presets.forEach { rule -> OptionRow(formats.repeat(rule, start), current != null && rule.meansSameAs(current, start), { choose(rule) }) }
                OptionRow("Custom", !isPreset, { isCustom = true })
            }
        }
    }
}

/** "Every week" and "every week on Thursday" are the same thing for a task that starts on a Thursday. */
private fun Recurrence.meansSameAs(other: Recurrence, start: LocalDate): Boolean {
    fun Recurrence.normal() = if (unit == RepeatUnit.WEEK && daysOfWeek.isEmpty()) copy(daysOfWeek = setOf(start.dayOfWeek)) else this
    return normal() == other.normal()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomRepeat(initial: Recurrence, start: LocalDate, now: LocalDateTime, onConfirm: (Recurrence) -> Unit, onBack: () -> Unit) {
    val formats = LocalFormats.current
    var rule by remember { mutableStateOf(if (initial.unit == RepeatUnit.WEEK && initial.daysOfWeek.isEmpty()) initial.copy(daysOfWeek = setOf(start.dayOfWeek)) else initial) }
    var isPickingEnd by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Every", style = MaterialTheme.typography.labelLarge, color = NudgeTheme.colors.inkSecondary)
        NumberField(rule.interval, { rule = rule.copy(interval = it) }, 1..99, Modifier.fillMaxWidth(), label = "Repeat interval")
        SegmentedChoice(
            listOf(RepeatUnit.DAY to "Days", RepeatUnit.WEEK to "Weeks", RepeatUnit.MONTH to "Months", RepeatUnit.YEAR to "Years"), rule.unit,
            { unit -> rule = rule.copy(unit = unit, daysOfWeek = if (unit == RepeatUnit.WEEK) rule.daysOfWeek.ifEmpty { setOf(start.dayOfWeek) } else emptySet()) },
        )
        if (rule.unit == RepeatUnit.WEEK) {
            WeekdayPicker(rule.daysOfWeek, { days -> if (days.isNotEmpty()) rule = rule.copy(daysOfWeek = days) })
        }
        if (rule.unit == RepeatUnit.MONTH) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                monthlyModes(start).forEach { mode ->
                    ChoiceChip("On " + formats.monthlyDetail(mode, start), rule.monthlyMode == mode, { rule = rule.copy(monthlyMode = mode) })
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceChip("Never ends", rule.until == null, { rule = rule.copy(until = null) })
            ChoiceChip(rule.until?.let { "Ends " + formats.day(it, now.toLocalDate()) } ?: "End date", rule.until != null, { isPickingEnd = true })
        }
        Hairline()
        Text(formats.repeat(rule, start), style = MaterialTheme.typography.titleMedium, color = NudgeTheme.colors.ink)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NudgeButton("Back", onBack, Modifier.weight(1f), ButtonKind.SECONDARY)
            NudgeButton("Set", { onConfirm(rule) }, Modifier.weight(1.6f))
        }
    }

    if (isPickingEnd) {
        WhenSheet(
            "Repeat until", rule.until ?: maxOf(start, now.toLocalDate()).plusMonths(1), emptyList(), now,
            onConfirm = { date, _ -> rule = rule.copy(until = date) }, onDismiss = { isPickingEnd = false }, allowNoDate = false, withTimes = false,
        )
    }
}

private fun monthlyModes(start: LocalDate): List<MonthlyMode> = buildList {
    add(MonthlyMode.DAY_OF_MONTH)
    add(MonthlyMode.WEEKDAY_OF_MONTH)
    // Offered only where they apply, i.e. when the start date is the last such weekday or the last day.
    if (start.plusWeeks(1).month != start.month && ScheduleEngine.weekdayOrdinal(start) <= 4) add(MonthlyMode.LAST_WEEKDAY)
    if (start == YearMonth.from(start).atEndOfMonth()) add(MonthlyMode.LAST_DAY)
}

/** Seven round toggles, in the user's own week order. */
@Composable
fun WeekdayPicker(selected: Set<DayOfWeek>, onChange: (Set<DayOfWeek>) -> Unit, modifier: Modifier = Modifier) {
    val colors = NudgeTheme.colors
    val formats = LocalFormats.current
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        (0L..6L).map { formats.weekStart.plus(it) }.forEach { day ->
            val isOn = day in selected
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(if (isOn) colors.ink else colors.inset)
                    .toggleable(isOn, role = Role.Checkbox) { onChange(if (isOn) selected - day else selected + day) }
                    .semantics { contentDescription = formats.weekday(day, TextStyle.FULL) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    formats.weekday(day, TextStyle.NARROW), style = MaterialTheme.typography.labelLarge,
                    color = if (isOn) MaterialTheme.colorScheme.onPrimary else colors.ink,
                )
            }
        }
    }
}

/** Heads-ups before the due time; any number of them. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LeadSheet(selected: List<Int>, onConfirm: (List<Int>) -> Unit, onDismiss: () -> Unit) {
    val formats = LocalFormats.current
    var chosen by remember { mutableStateOf(selected.toSet()) }
    var isCustom by remember { mutableStateOf(false) }
    NudgeSheet(onDismiss, title = "Heads-up", subtitle = "An early reminder, on top of the one at the due time") { sheet ->
        FlowRow(Modifier.padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            (LEADS + chosen).distinct().sorted().forEach { minutes ->
                ChoiceChip(formats.lead(minutes), minutes in chosen, { chosen = if (minutes in chosen) chosen - minutes else chosen + minutes }, isToggle = true)
            }
            ChoiceChip("Custom", false, { isCustom = true })
        }
        SheetRow(Modifier.padding(top = 20.dp)) {
            NudgeButton(if (chosen.isEmpty()) "No heads-up" else "Set", { sheet.close { onDismiss(); onConfirm(chosen.sortedDescending()) } }, Modifier.weight(1f))
        }
    }
    if (isCustom) DurationDialog("How long before?", 45, { chosen = chosen + it }, { isCustom = false }, confirmLabel = "Add")
}

/** How often to come back while the user has not reacted. `null` follows the priority, `0` reminds once. */
@Composable
fun FollowUpSheet(selected: Int?, defaultLabel: String?, onConfirm: (Int?) -> Unit, onDismiss: () -> Unit, title: String = "If you miss it") {
    val formats = LocalFormats.current
    var isCustom by remember { mutableStateOf(false) }
    NudgeSheet(onDismiss, title = title, subtitle = "Nudge keeps reminding you until you deal with it") { sheet ->
        fun choose(minutes: Int?) = sheet.close { onDismiss(); onConfirm(minutes) }
        if (defaultLabel != null) OptionRow("Default", selected == null, { choose(null) }, text = defaultLabel)
        OptionRow("Remind only once", selected == 0, { choose(0) })
        (INTERVALS + listOfNotNull(selected).filter { it > 0 }).distinct().sorted().forEach { minutes ->
            OptionRow(everyText(formats, minutes), selected == minutes, { choose(minutes) })
        }
        OptionRow("Custom", false, { isCustom = true })
    }
    if (isCustom) DurationDialog("Remind again every", selected?.takeIf { it > 0 } ?: 20, { onConfirm(it); onDismiss() }, { isCustom = false })
}

fun everyText(formats: Formats, minutes: Int): String = if (minutes <= 0) "Only once" else "Every " + ReminderText.everyLabel(formats, minutes)

private val LEADS = listOf(5, 10, 15, 30, 60, 120, 1_440, 2_880, 10_080)
private val INTERVALS = listOf(5, 10, 15, 30, 60, 120, 1_440)
