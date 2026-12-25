package com.nudge.app.ui.habits

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nudge.app.di.AppContainer
import com.nudge.app.domain.habit.HabitStats
import com.nudge.app.domain.habit.HabitSummary
import com.nudge.app.domain.habit.PeriodProgress
import com.nudge.app.domain.habit.Streak
import com.nudge.app.domain.habit.StreakUnit
import com.nudge.app.domain.model.HabitWithEntries
import com.nudge.app.ui.common.LocalFormats
import com.nudge.app.ui.common.minutes
import com.nudge.app.ui.components.ActionRow
import com.nudge.app.ui.components.Bar
import com.nudge.app.ui.components.BarChart
import com.nudge.app.ui.components.ButtonKind
import com.nudge.app.ui.components.ConfirmDialog
import com.nudge.app.ui.components.DetailScaffold
import com.nudge.app.ui.components.IconCatalog
import com.nudge.app.ui.components.MonthHeader
import com.nudge.app.ui.components.NavigationRow
import com.nudge.app.ui.components.NudgeButton
import com.nudge.app.ui.components.NudgeCard
import com.nudge.app.ui.components.NudgeSheet
import com.nudge.app.ui.components.NumberField
import com.nudge.app.ui.components.RoundIconButton
import com.nudge.app.ui.components.ToneIcon
import com.nudge.app.ui.components.WeekdayNames
import com.nudge.app.ui.components.monthWeeks
import com.nudge.app.ui.theme.NudgeTheme
import com.nudge.app.ui.theme.Tone
import com.nudge.app.ui.theme.tabular
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.YearMonth

sealed interface HabitDetailState {
    data object Loading : HabitDetailState
    data object Gone : HabitDetailState
    data class Showing(
        val item: HabitWithEntries, val today: LocalDate, val stats: HabitStats, val summary: HabitSummary, val trend: List<Pair<LocalDate, PeriodProgress>>,
    ) : HabitDetailState
}

class HabitDetailViewModel(container: AppContainer, habitId: Long) : ViewModel() {
    val interactions = HabitInteractions(container)

    val state: StateFlow<HabitDetailState> = combine(
        container.habits.habit(habitId), container.settings.settings.map { it.firstDayOfWeek }.distinctUntilChanged(),
        container.clock.minutes().map { it.atZone(container.clock.zone()).toLocalDate() }.distinctUntilChanged(),
    ) { habit, weekStart, today ->
        if (habit == null) return@combine HabitDetailState.Gone
        val stats = HabitStats(weekStart)
        HabitDetailState.Showing(habit, today, stats, stats.summary(habit, today), stats.weeklyTrend(habit, today, WEEKS))
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HabitDetailState.Loading)

    private companion object {
        const val WEEKS = 12
    }
}

@Composable
fun HabitDetailScreen(state: HabitDetailState, interactions: HabitInteractions, onBack: () -> Unit, onEdit: () -> Unit) {
    if (state is HabitDetailState.Gone) LaunchedEffect(Unit) { onBack() }
    if (state !is HabitDetailState.Showing) {
        DetailScaffold(onBack) { }
        return
    }
    val habit = state.item.habit
    var isMenuOpen by remember { mutableStateOf(false) }
    var isDeleting by remember { mutableStateOf(false) }

    DetailScaffold(
        onBack,
        actions = {
            RoundIconButton(Icons.Rounded.Edit, "Edit", onEdit)
            RoundIconButton(Icons.Rounded.MoreVert, "More", { isMenuOpen = true })
        },
    ) {
        item { Header(state) }
        if (!habit.isArchived) item { TodayCard(state, interactions) }
        item { StatTiles(state.summary) }
        item { MonthCard(state, interactions) }
        item { TrendCard(state) }
        item { RemindersCard(state, onEdit) }
    }

    if (isMenuOpen) {
        NudgeSheet({ isMenuOpen = false }) { sheet ->
            fun choose(action: () -> Unit): () -> Unit = { sheet.close { isMenuOpen = false; action() } }
            if (habit.isArchived) {
                ActionRow("Bring back", Icons.Rounded.Unarchive, choose { interactions.setArchived(habit, false) })
            } else {
                ActionRow("Archive", Icons.Rounded.Archive, choose { interactions.setArchived(habit, true); onBack() }, text = "Pauses reminders and keeps the history")
            }
            ActionRow("Delete", Icons.Rounded.DeleteOutline, choose { isDeleting = true }, color = NudgeTheme.colors.signalText)
        }
    }
    if (isDeleting) {
        ConfirmDialog(
            "Delete \u201C${habit.name}\u201D?", "Its whole history goes with it. Archive it instead if you only want a break.", "Delete",
            onConfirm = { interactions.delete(habit) }, onDismiss = { isDeleting = false },
        )
    }
}

@Composable
private fun Header(state: HabitDetailState.Showing) {
    val colors = NudgeTheme.colors
    val habit = state.item.habit
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        ToneIcon(IconCatalog.vector(habit.icon), NudgeTheme.tone(habit.color), size = 56.dp)
        Column(Modifier.padding(start = 16.dp)) {
            Text(habit.name, style = MaterialTheme.typography.headlineMedium, color = colors.ink, modifier = Modifier.semantics { heading() })
            val goal = if (habit.target > 1) " \u00B7 ${habit.target} ${habit.unit.ifEmpty { "times" }} a day" else ""
            val text = if (habit.isArchived) "Archived" else LocalFormats.current.habitSchedule(habit.schedule) + goal
            Text(text, style = MaterialTheme.typography.bodyMedium, color = colors.inkSecondary, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

@Composable
private fun TodayCard(state: HabitDetailState.Showing, interactions: HabitInteractions) {
    val colors = NudgeTheme.colors
    val habit = state.item.habit
    val count = state.item.countOn(state.today)
    val isDone = state.item.isDoneOn(state.today)
    NudgeCard(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 18.dp, end = 12.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Today", style = MaterialTheme.typography.titleMedium, color = colors.ink)
                val text = when {
                    habit.target > 1 -> "$count of ${habit.target} ${habit.unit}".trim()
                    isDone -> "Done"
                    state.stats.isExpectedOn(state.item, state.today) -> "Still open"
                    else -> "Not planned, but it still counts"
                }
                Text(text, style = MaterialTheme.typography.bodyMedium, color = if (isDone) colors.doneText else colors.inkSecondary)
            }
            if (habit.target > 1) {
                RoundIconButton(Icons.Rounded.Remove, "One less", { interactions.setCount(habit, state.today, count - 1) }, background = colors.inset, enabled = count > 0)
                Spacer(Modifier.padding(4.dp))
                RoundIconButton(Icons.Rounded.Add, "One more", { interactions.setCount(habit, state.today, count + 1) }, background = colors.ink, tint = MaterialTheme.colorScheme.onPrimary)
            } else {
                NudgeButton(
                    if (isDone) "Undo" else "Check in", { interactions.setCount(habit, state.today, if (isDone) 0 else 1) },
                    kind = if (isDone) ButtonKind.SECONDARY else ButtonKind.PRIMARY, icon = if (isDone) null else Icons.Rounded.Check,
                )
            }
        }
    }
}

@Composable
private fun StatTiles(summary: HabitSummary) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatTile(summary.current.length.toString(), "${unit(summary.current)}, current streak", Modifier.weight(1f))
            StatTile(summary.best.length.toString(), "${unit(summary.best)}, best streak", Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatTile(summary.last30Days?.let { "${Math.round(it * 100)}%" } ?: "\u2013", "of the last 30 days", Modifier.weight(1f))
            StatTile(summary.totalDaysDone.toString(), if (summary.totalDaysDone == 1) "day done in total" else "days done in total", Modifier.weight(1f))
        }
    }
}

private fun unit(streak: Streak): String = when (streak.unit) {
    StreakUnit.DAYS -> if (streak.length == 1) "day" else "days"
    StreakUnit.TIMES -> "in a row"
    StreakUnit.WEEKS -> if (streak.length == 1) "week" else "weeks"
}

@Composable
private fun StatTile(value: String, label: String, modifier: Modifier) {
    NudgeCard(modifier.semantics(mergeDescendants = true) { }) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
            Text(value, style = MaterialTheme.typography.displaySmall, color = NudgeTheme.colors.ink)
            Text(label, style = MaterialTheme.typography.bodySmall, color = NudgeTheme.colors.inkSecondary)
        }
    }
}

/** The month as a calendar of filled days. Any past day can be corrected. */
@Composable
private fun MonthCard(state: HabitDetailState.Showing, interactions: HabitInteractions) {
    val colors = NudgeTheme.colors
    val formats = LocalFormats.current
    val habit = state.item.habit
    val tone = NudgeTheme.tone(habit.color)
    var month by remember { mutableStateOf(YearMonth.from(state.today)) }
    var editing by remember { mutableStateOf<LocalDate?>(null) }
    NudgeCard(Modifier.fillMaxWidth(), animatesSize = true) {
        Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 16.dp)) {
            MonthHeader(month, formats.month(month), { month = it }, Modifier.padding(start = 6.dp))
            WeekdayNames(formats, Modifier.padding(vertical = 4.dp))
            remember(month, formats.weekStart) { monthWeeks(month, formats) }.forEach { week ->
                Row(Modifier.fillMaxWidth()) {
                    week.forEach { date ->
                        if (YearMonth.from(date) != month) {
                            Spacer(Modifier.weight(1f))
                        } else {
                            DayCell(state.stats.dayOf(state.item, date, state.today), date == state.today, tone, formats.longDay(date), Modifier.weight(1f)) {
                                if (habit.target > 1) editing = date else interactions.setCount(habit, date, if (state.item.isDoneOn(date)) 0 else 1)
                            }
                        }
                    }
                }
            }
            val progress = state.stats.monthProgress(state.item, month, state.today)
            Text(
                if (progress.expected == 0) "Tap a day to fill it in" else "${progress.done} of ${progress.expected} done, ${percent(progress)}",
                style = MaterialTheme.typography.bodySmall, color = colors.inkSecondary, modifier = Modifier.padding(start = 6.dp, top = 10.dp),
            )
        }
    }
    editing?.let { date ->
        CountDialog(formats.day(date, state.today), state.item.countOn(date), habit.unit, { interactions.setCount(habit, date, it) }) { editing = null }
    }
}

@Composable
private fun DayCell(day: HabitDay, isToday: Boolean, tone: Tone, longDay: String, modifier: Modifier, onTap: () -> Unit) {
    val colors = NudgeTheme.colors
    val canEdit = day.state != DayState.AHEAD
    val (background, text) = when (day.state) {
        DayState.DONE -> tone.ink to colors.card
        DayState.PARTLY -> tone.soft to tone.ink
        DayState.AHEAD -> Color.Transparent to colors.inkFaint
        DayState.FREE -> Color.Transparent to colors.inkSecondary
        DayState.OPEN, DayState.MISSED -> colors.inset to colors.ink
    }
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier.aspectRatio(1f).padding(2.dp).clip(shape).background(background).then(if (isToday) Modifier.border(1.5.dp, colors.ink, shape) else Modifier)
            .clickable(enabled = canEdit, onClick = onTap)
            .clearAndSetSemantics {
                contentDescription = "$longDay, ${day.state.label()}"
                if (canEdit) {
                    role = Role.Button
                    onClick { onTap(); true }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(day.date.dayOfMonth.toString(), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium).tabular(), color = text)
    }
}

@Composable
private fun CountDialog(title: String, initial: Int, unit: String, onConfirm: (Int) -> Unit, onDismiss: () -> Unit) {
    var count by remember { mutableIntStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                NumberField(count, { count = it }, 0..999, Modifier.fillMaxWidth())
                if (unit.isNotEmpty()) Text(unit, style = MaterialTheme.typography.bodyMedium, color = NudgeTheme.colors.inkSecondary)
            }
        },
        confirmButton = { NudgeButton("Set", { onDismiss(); onConfirm(count) }) },
        dismissButton = { NudgeButton("Cancel", onDismiss, kind = ButtonKind.QUIET) },
        containerColor = NudgeTheme.colors.card, tonalElevation = 0.dp,
    )
}

@Composable
private fun TrendCard(state: HabitDetailState.Showing) {
    val formats = LocalFormats.current
    NudgeCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            Text("Last ${state.trend.size} weeks", style = MaterialTheme.typography.titleMedium, color = NudgeTheme.colors.ink)
            BarChart(
                state.trend.mapIndexed { index, (week, progress) ->
                    val span = if (index == state.trend.lastIndex) "This week" else "Week of ${formats.shortDate(week)}"
                    val label = when (index) {
                        0, state.trend.size / 2 -> formats.shortDate(week)
                        state.trend.lastIndex -> "Now"
                        else -> ""
                    }
                    Bar(label, progress.ratio, if (progress.expected == 0) "$span: nothing planned" else "$span: ${progress.done} of ${progress.expected}, ${percent(progress)}")
                },
                NudgeTheme.tone(state.item.habit.color).fill, Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun RemindersCard(state: HabitDetailState.Showing, onEdit: () -> Unit) {
    val formats = LocalFormats.current
    val times = state.item.habit.reminderTimes
    NudgeCard(Modifier.fillMaxWidth()) {
        NavigationRow(
            if (times.isEmpty()) "No reminders" else "Reminds you", onEdit, text = if (times.isEmpty()) "Tap to add one" else "At " + formats.times(times) + ", until it\u2019s done",
            icon = if (times.isEmpty()) Icons.Rounded.NotificationsNone else Icons.Rounded.NotificationsActive,
        )
    }
}
