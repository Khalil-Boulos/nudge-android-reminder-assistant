package com.nudge.app.ui.habits

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nudge.app.domain.format.Formats
import com.nudge.app.domain.habit.HabitDraft
import com.nudge.app.domain.habit.PeriodProgress
import com.nudge.app.domain.habit.Streak
import com.nudge.app.domain.habit.StreakUnit
import com.nudge.app.domain.model.Habit
import com.nudge.app.ui.common.LocalFormats
import com.nudge.app.ui.components.Bar
import com.nudge.app.ui.components.BarChart
import com.nudge.app.ui.components.EmptyState
import com.nudge.app.ui.components.Hairline
import com.nudge.app.ui.components.IconCatalog
import com.nudge.app.ui.components.NudgeButton
import com.nudge.app.ui.components.NudgeCard
import com.nudge.app.ui.components.ProgressRing
import com.nudge.app.ui.components.Scene
import com.nudge.app.ui.components.SectionHeader
import com.nudge.app.ui.components.SettingRow
import com.nudge.app.ui.components.TabList
import com.nudge.app.ui.components.TabTitle
import com.nudge.app.ui.components.TextAction
import com.nudge.app.ui.components.ToneIcon
import com.nudge.app.ui.components.drawTick
import com.nudge.app.ui.theme.NudgeTheme
import com.nudge.app.ui.theme.Tone
import com.nudge.app.ui.theme.medium
import java.time.LocalDate
import java.time.format.TextStyle

@Composable
fun HabitsScreen(
    state: HabitsState?, interactions: HabitInteractions, openHabit: (Long) -> Unit, addHabit: (HabitDraft?) -> Unit, contentPadding: PaddingValues,
    list: LazyListState = rememberLazyListState(),
) {
    if (state == null) return
    TabList(contentPadding, state = list, spacing = 12.dp) {
        item(key = "title") { TabTitle("Habits") }
        if (state.isEmpty) {
            item(key = "empty") {
                EmptyState(Scene.HABITS, "Small steps add up", "Pick something to do regularly. Nudge reminds you and keeps count.") {
                    NudgeButton("Create a habit", { addHabit(null) })
                }
            }
            item(key = "ideas") { Ideas(addHabit) }
        } else {
            item(key = "week") { WeekCard(state) }
            items(state.due, key = { it.habit.id }) { card -> HabitCard(card, state.today, interactions, { openHabit(card.habit.id) }, Modifier.animateItem()) }
            if (state.resting.isNotEmpty()) {
                item(key = "resting") { SectionHeader("Not today", Modifier.animateItem().padding(top = 6.dp)) }
                items(state.resting, key = { it.habit.id }) { card -> HabitCard(card, state.today, interactions, { openHabit(card.habit.id) }, Modifier.animateItem()) }
            }
        }
        if (state.archived.isNotEmpty()) {
            item(key = "archived") {
                Column {
                    SectionHeader("Archived", Modifier.padding(top = 6.dp))
                    NudgeCard(Modifier.fillMaxWidth()) {
                        state.archived.forEachIndexed { index, habit ->
                            if (index > 0) Hairline(inset = 18.dp)
                            SettingRow(habit.name, onClick = { openHabit(habit.id) }) { TextAction("Restore", { interactions.setArchived(habit, false) }) }
                        }
                    }
                }
            }
        }
    }
}

/** How the week is going across all habits. */
@Composable
private fun WeekCard(state: HabitsState) {
    val colors = NudgeTheme.colors
    val formats = LocalFormats.current
    NudgeCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("This week", style = MaterialTheme.typography.titleMedium, color = colors.ink)
                    Text("${state.thisWeek.done} of ${Formats.plural(state.thisWeek.expected, "check-in")} done", style = MaterialTheme.typography.bodySmall, color = colors.inkSecondary)
                }
                Text(percent(state.thisWeek) ?: "\u2013", style = MaterialTheme.typography.displaySmall, color = colors.ink)
            }
            BarChart(
                state.week.map { (date, progress) ->
                    Bar(formats.weekday(date.dayOfWeek, TextStyle.NARROW), if (date > state.today) null else progress.ratio, readout(date, progress, state.today, formats))
                },
                colors.done, Modifier.padding(top = 12.dp), height = 72.dp, current = state.week.indexOfFirst { it.first == state.today }.coerceAtLeast(0),
            )
        }
    }
}

private fun readout(date: LocalDate, progress: PeriodProgress, today: LocalDate, formats: Formats): String {
    val day = formats.day(date, today)
    return when {
        date > today -> "$day is still ahead"
        progress.expected == 0 -> "$day: nothing planned"
        else -> "$day: ${progress.done} of ${progress.expected} done"
    }
}

fun percent(progress: PeriodProgress): String? = progress.ratio?.let { "${Math.round(it * 100)}%" }

fun streakText(streak: Streak): String = when (streak.unit) {
    StreakUnit.DAYS -> "${Formats.plural(streak.length, "day")} in a row"
    StreakUnit.TIMES -> "${streak.length} in a row"
    StreakUnit.WEEKS -> "${Formats.plural(streak.length, "week")} in a row"
}

@Composable
private fun HabitCard(card: HabitCardState, today: LocalDate, interactions: HabitInteractions, onOpen: () -> Unit, modifier: Modifier) {
    val colors = NudgeTheme.colors
    val formats = LocalFormats.current
    val habit = card.habit
    val tone = NudgeTheme.tone(habit.color)
    NudgeCard(modifier.fillMaxWidth(), onClick = onOpen, onClickLabel = "Open") {
        Row(Modifier.padding(start = 16.dp, end = 12.dp, top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            ToneIcon(IconCatalog.vector(habit.icon), tone, size = 42.dp)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(habit.name, style = MaterialTheme.typography.titleMedium, color = colors.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val streak = if (card.streak.length > 0) streakText(card.streak) else "No streak yet"
                Text("${formats.habitSchedule(habit.schedule)} \u00B7 $streak", style = MaterialTheme.typography.bodySmall, color = colors.inkSecondary, modifier = Modifier.padding(top = 2.dp))
            }
            CheckInButton(habit, card.today, tone) { interactions.tap(habit, card.today) }
        }
        Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 10.dp)) {
            card.week.forEach { day -> DayMark(day, today, tone, formats, Modifier.weight(1f)) { interactions.tap(habit, day) } }
        }
    }
}

/** Checks in for today. Goals with several steps fill up like a glass. */
@Composable
fun CheckInButton(habit: Habit, day: HabitDay, tone: Tone, onTap: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val isDone = day.state == DayState.DONE
    val status = if (isDone) "done" else "${day.count} of ${habit.target}"
    Box(
        Modifier.size(52.dp).clip(CircleShape)
            .clickable(role = Role.Button, onClickLabel = if (isDone) "Reset" else "Check in") {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                onTap()
            }
            .semantics { contentDescription = "${habit.name}, $status" },
        contentAlignment = Alignment.Center,
    ) {
        ProgressRing(day.progress, tone.fill, tone.soft, if (day.count > 0) tone.fill else Color.Transparent, size = 48.dp, stroke = 4.5.dp) {
            when {
                isDone -> Icon(Icons.Rounded.Check, contentDescription = null, tint = tone.ink, modifier = Modifier.size(24.dp))
                habit.target > 1 -> Text("${day.count}/${habit.target}", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = NudgeTheme.colors.ink)
                else -> Icon(Icons.Rounded.Add, contentDescription = null, tint = tone.ink, modifier = Modifier.size(22.dp))
            }
        }
    }
}

/** One day of the week. Past days can be corrected by tapping them. */
@Composable
private fun DayMark(day: HabitDay, today: LocalDate, tone: Tone, formats: Formats, modifier: Modifier, onTap: () -> Unit) {
    val colors = NudgeTheme.colors
    val isToday = day.date == today
    val path = remember { Path() }
    val drawn = remember { Path() }
    val measure = remember { PathMeasure() }
    val label = "${formats.day(day.date, today)}: ${day.state.label()}"
    val canEdit = day.date <= today
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).clickable(enabled = canEdit, onClick = onTap)
            .clearAndSetSemantics {
                contentDescription = label
                if (canEdit) {
                    role = Role.Button
                    onClick { onTap(); true }
                }
            }
            .height(52.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Text(
            formats.weekday(day.date.dayOfWeek, TextStyle.NARROW), color = if (isToday) colors.ink else colors.inkSecondary,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium),
        )
        Canvas(Modifier.padding(top = 5.dp).size(22.dp)) {
            val stroke = 2.dp.toPx()
            val ring = Stroke(stroke)
            when (day.state) {
                DayState.DONE -> {
                    drawCircle(tone.fill)
                    drawTick(if (colors.isDark) colors.card else Color.White, 1f, path, drawn, measure)
                }
                DayState.PARTLY -> {
                    drawCircle(tone.soft)
                    drawArc(
                        tone.fill, -90f, 360f * day.progress, false, Offset(stroke / 2, stroke / 2), Size(size.width - stroke, size.height - stroke),
                        style = Stroke(stroke, cap = StrokeCap.Round),
                    )
                }
                DayState.OPEN -> drawCircle(if (isToday) colors.inkSecondary else colors.inkFaint, radius = (size.minDimension - stroke) / 2, style = ring)
                DayState.MISSED -> drawCircle(colors.inkFaint, radius = (size.minDimension - stroke) / 2, style = ring)
                DayState.FREE, DayState.AHEAD -> drawCircle(colors.inkFaint, radius = 2.5.dp.toPx())
            }
        }
    }
}

fun DayState.label(): String = when (this) {
    DayState.DONE -> "done"
    DayState.PARTLY -> "partly done"
    DayState.OPEN -> "open"
    DayState.MISSED -> "missed"
    DayState.FREE -> "not planned"
    DayState.AHEAD -> "still ahead"
}

@Composable
private fun Ideas(addHabit: (HabitDraft?) -> Unit) {
    val formats = LocalFormats.current
    Column {
        SectionHeader("Ideas to start with")
        NudgeCard(Modifier.fillMaxWidth()) {
            HabitDraft.IDEAS.forEachIndexed { index, idea ->
                if (index > 0) Hairline(inset = 70.dp)
                Row(
                    Modifier.fillMaxWidth().clickable(role = Role.Button) { addHabit(idea) }.padding(horizontal = 16.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ToneIcon(IconCatalog.vector(idea.icon), NudgeTheme.tone(idea.tone), size = 38.dp)
                    Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                        Text(idea.name, style = MaterialTheme.typography.bodyLarge.medium(), color = NudgeTheme.colors.ink)
                        val goal = if (idea.target > 1) "${idea.target} ${idea.unit} a day" else formats.habitSchedule(idea.schedule)
                        Text(goal, style = MaterialTheme.typography.bodySmall, color = NudgeTheme.colors.inkSecondary)
                    }
                    Icon(Icons.Rounded.Add, contentDescription = null, tint = NudgeTheme.colors.inkSecondary, modifier = Modifier.size(22.dp))
                }
            }
        }
    }
}
