package com.nudge.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.nudge.app.domain.format.Formats
import com.nudge.app.domain.habit.StreakUnit
import com.nudge.app.domain.insight.Insight
import com.nudge.app.platform.ReminderHealth
import com.nudge.app.ui.common.LocalFormats
import com.nudge.app.ui.components.DayTrack
import com.nudge.app.ui.components.Dot
import com.nudge.app.ui.components.IconCatalog
import com.nudge.app.ui.components.NudgeCard
import com.nudge.app.ui.components.ProgressRing
import com.nudge.app.ui.components.RoundIconButton
import com.nudge.app.ui.components.ScreenPadding
import com.nudge.app.ui.components.TextAction
import com.nudge.app.ui.components.TrackState
import com.nudge.app.ui.components.fullBleed
import com.nudge.app.ui.tasks.TaskView
import com.nudge.app.ui.theme.NudgeTheme
import com.nudge.app.ui.theme.medium
import java.time.Duration
import java.time.LocalTime

/** The day in one card: how far along it is, what is left, and when things happen. */
@Composable
fun HeroCard(state: HomeState, openTasks: (TaskView) -> Unit, modifier: Modifier = Modifier) {
    val colors = NudgeTheme.colors
    val formats = LocalFormats.current
    val summary = state.summary
    // On the smallest phones the words next to the ring need the room more than the ring does.
    val isNarrow = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() } < 350.dp
    NudgeCard(modifier.fillMaxWidth(), color = colors.hero, shape = RoundedCornerShape(28.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 10.dp, top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            ProgressRing(
                summary.progress, color = if (summary.isAllDone) colors.heroDone else colors.onHero, track = colors.heroTrack,
                tip = when {
                    summary.isAllDone -> colors.heroDone
                    summary.total == 0 -> Color.Transparent
                    else -> colors.heroSignal
                },
                size = if (isNarrow) 104.dp else 124.dp, stroke = 10.dp,
                modifier = Modifier.semantics { contentDescription = "${summary.completed} of ${Formats.plural(summary.total, "task")} done today" },
            ) { RingLabel(state) }
            Column(Modifier.weight(1f).padding(start = if (isNarrow) 6.dp else 14.dp)) {
                HeroStat(summary.remaining, "remaining", colors.onHero) { openTasks(TaskView.TODAY) }
                HeroStat(summary.completed, "completed", colors.heroDone) { openTasks(TaskView.COMPLETED) }
                HeroStat(summary.overdue, "overdue", colors.heroSignal) { openTasks(TaskView.OVERDUE) }
            }
        }
        NextLine(state, Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp))
        DayTrack(
            state.marks, state.now.toLocalTime(), hourLabel = { hour -> hourLabel(hour, formats) }, description = trackDescription(state, formats),
            modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 2.dp, bottom = 14.dp),
        )
    }
}

@Composable
private fun RingLabel(state: HomeState) {
    val colors = NudgeTheme.colors
    if (state.summary.isAllDone) {
        Icon(Icons.Rounded.Check, contentDescription = null, tint = colors.heroDone, modifier = Modifier.size(44.dp))
        return
    }
    if (state.summary.total == 0) {
        Text("Clear", style = MaterialTheme.typography.titleLarge, color = colors.onHeroSecondary, modifier = Modifier.clearAndSetSemantics { })
        return
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clearAndSetSemantics { }) {
        Text(
            buildAnnotatedString {
                append(state.summary.completed.toString())
                withStyle(SpanStyle(color = colors.onHeroSecondary)) { append("/${state.summary.total}") }
            },
            style = MaterialTheme.typography.headlineLarge, color = colors.onHero,
        )
        Text("done", style = MaterialTheme.typography.labelMedium, color = colors.onHeroSecondary)
    }
}

/** Number, name and dot; the dots double as the legend for the day track below. */
@Composable
private fun HeroStat(count: Int, label: String, dot: Color, onClick: () -> Unit) {
    val colors = NudgeTheme.colors
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick).heightIn(min = 44.dp).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Dot(dot, size = 8.dp)
        Text(
            count.toString(), style = MaterialTheme.typography.titleLarge, color = colors.onHero, textAlign = TextAlign.Start,
            modifier = Modifier.padding(start = 12.dp),
        )
        Text(label, style = MaterialTheme.typography.bodyMedium, color = colors.onHeroSecondary, modifier = Modifier.padding(start = 6.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun NextLine(state: HomeState, modifier: Modifier) {
    val colors = NudgeTheme.colors
    val formats = LocalFormats.current
    val next = state.next
    Text(
        buildAnnotatedString {
            if (next?.slot?.time != null) {
                append("Next: ")
                withStyle(SpanStyle(color = colors.onHero)) { append(next.task.title) }
                append(" ${untilNext(state.now.toLocalTime(), next.slot.time, formats)}")
            } else {
                append(
                    when {
                        state.summary.overdue > 0 -> "Nothing else is timed for today"
                        state.summary.remaining > 0 -> "No fixed times left today"
                        state.summary.isAllDone -> "All done for today"
                        else -> "Nothing is planned for today"
                    },
                )
            }
        },
        style = MaterialTheme.typography.bodyMedium, color = colors.onHeroSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = modifier,
    )
}

private fun untilNext(now: LocalTime, at: LocalTime, formats: Formats): String {
    val minutes = Duration.between(now, at).toMinutes()
    return when {
        minutes < 1 -> "now"
        minutes < 60 -> "in $minutes min"
        else -> "at ${formats.time(at)}"
    }
}

private fun hourLabel(hour: Int, formats: Formats): String = when {
    formats.is24Hour -> if (hour == 24) "24:00" else formats.time(LocalTime.of(hour, 0))
    hour == 0 || hour == 24 -> "12 AM"
    hour < 12 -> "$hour AM"
    hour == 12 -> "12 PM"
    else -> "${hour - 12} PM"
}

private fun trackDescription(state: HomeState, formats: Formats): String {
    if (state.marks.isEmpty()) return "No timed tasks today"
    val times = state.marks.sortedBy { it.time }.joinToString { mark ->
        formats.time(mark.time) + when (mark.state) {
            TrackState.DONE -> " done"
            TrackState.OPEN -> ""
            TrackState.OVERDUE -> " overdue"
        }
    }
    return "Today\u2019s timeline: $times"
}

/** Shown while something outside the app keeps reminders from arriving. */
@Composable
fun HealthBanner(health: ReminderHealth, onFix: () -> Unit, modifier: Modifier = Modifier) {
    val colors = NudgeTheme.colors
    NudgeCard(modifier.fillMaxWidth(), onClick = onFix, color = colors.signalSoft) {
        Row(Modifier.padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.NotificationsOff, contentDescription = null, tint = colors.signalText, modifier = Modifier.size(22.dp))
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                val (title, text) = when {
                    !health.notificationsAllowed -> "Notifications are off" to "Nudge can\u2019t remind you of anything until they are on."
                    !health.exactAlarmsAllowed -> "Reminders may be late" to "Allow exact alarms so they arrive on time."
                    else -> "Some reminders are blocked" to health.blockedChannels.joinToString()
                }
                Text(title, style = MaterialTheme.typography.titleSmall, color = colors.ink)
                Text(text, style = MaterialTheme.typography.bodySmall, color = colors.inkSecondary)
            }
            TextAction("Fix", onFix, color = colors.signalText)
        }
    }
}

/** One observation and one thing to do about it. */
@Composable
fun InsightCard(insight: Insight, onAct: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val colors = NudgeTheme.colors
    val formats = LocalFormats.current
    val (text, action) = when (insight) {
        is Insight.OverduePileUp -> "${insight.count} tasks are overdue. A fresh start might help." to "Move them all to today"
        is Insight.OftenPostponed -> "You\u2019ve put off \u201C${insight.task.title}\u201D ${insight.task.postponeCount} times. Make it smaller, or let it go?" to "Take a look"
        is Insight.BetterTime ->
            "You usually get to \u201C${insight.task.title}\u201D around ${formats.time(insight.suggested)}." to "Remind me at ${formats.time(insight.suggested)}"
        is Insight.StreakAtRisk -> "${insight.habit.name}: ${insight.days} in a row. Don\u2019t let it end today." to "Check in now"
        is Insight.BusyDayAhead -> "Tomorrow is full, with ${insight.count} tasks." to "Look at tomorrow"
    }
    NudgeCard(modifier.fillMaxWidth()) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.padding(start = 18.dp, top = 23.dp)) { Dot(colors.signal, size = 8.dp) }
            Column(Modifier.weight(1f).padding(start = 12.dp, top = 16.dp, bottom = 4.dp)) {
                Text(text, style = MaterialTheme.typography.bodyMedium.medium(), color = colors.ink)
                // Shifted by its own touch padding, so it lines up with the text above.
                TextAction(action, onAct, Modifier.offset(x = (-12).dp), color = colors.signalText)
            }
            RoundIconButton(Icons.Rounded.Close, "Dismiss", onDismiss, tint = colors.inkSecondary, iconSize = 18.dp)
        }
    }
}

@Composable
fun HabitStrip(habits: List<HabitToday>, onCheckIn: (HabitToday) -> Unit, onOpen: (Long) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fullBleed().horizontalScroll(rememberScrollState()).padding(horizontal = ScreenPadding),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) { habits.forEach { HabitTile(it, { onCheckIn(it) }, { onOpen(it.habit.id) }) } }
}

@Composable
private fun HabitTile(item: HabitToday, onCheckIn: () -> Unit, onOpen: () -> Unit) {
    val colors = NudgeTheme.colors
    val tone = NudgeTheme.tone(item.habit.color)
    val haptics = LocalHapticFeedback.current
    NudgeCard(Modifier.width(116.dp), onClick = onOpen, onClickLabel = "Open", shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val status = if (item.isDone) "done" else "${item.count} of ${item.habit.target}"
            Box(
                Modifier.size(56.dp).clip(CircleShape)
                    .clickable(role = Role.Button, onClickLabel = if (item.isDone) "Reset today" else "Check in") {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        onCheckIn()
                    }
                    .semantics { contentDescription = "${item.habit.name}, $status" },
                contentAlignment = Alignment.Center,
            ) {
                ProgressRing(item.progress, tone.fill, tone.soft, if (item.progress > 0f) tone.fill else Color.Transparent, size = 56.dp, stroke = 5.dp) {
                    Icon(
                        if (item.isDone) Icons.Rounded.Check else IconCatalog.vector(item.habit.icon), contentDescription = null, tint = tone.ink,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
            Text(
                item.habit.name, style = MaterialTheme.typography.labelLarge, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 8.dp),
            )
            Text(
                if (item.habit.target > 1 && !item.isDone) "${item.count} of ${item.habit.target}" else streakText(item),
                style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary, maxLines = 1,
            )
        }
    }
}

private fun streakText(item: HabitToday): String = when {
    item.streak.length == 0 -> if (item.isDone) "Done" else "Not yet"
    else -> when (item.streak.unit) {
        StreakUnit.DAYS -> Formats.plural(item.streak.length, "day")
        StreakUnit.TIMES -> "${item.streak.length} in a row"
        StreakUnit.WEEKS -> Formats.plural(item.streak.length, "week")
    }
}

/** A sentence to try, styled like something that can be typed. */
@Composable
fun ExampleChip(text: String, onClick: () -> Unit) {
    val colors = NudgeTheme.colors
    Box(
        Modifier.clip(CircleShape).border(1.dp, colors.inkFaint, CircleShape).background(Color.Transparent).clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 44.dp).padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) { Text("\u201C$text\u201D", style = MaterialTheme.typography.bodyMedium.medium(), color = colors.ink) }
}
