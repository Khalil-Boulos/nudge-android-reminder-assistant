package com.nudge.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.nudge.app.domain.model.Category
import com.nudge.app.domain.model.Priority
import com.nudge.app.domain.task.AgendaItem
import com.nudge.app.domain.task.AgendaState
import com.nudge.app.ui.common.LocalFormats
import com.nudge.app.ui.theme.NudgeTheme
import com.nudge.app.ui.theme.medium
import com.nudge.app.ui.theme.tabular
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.ZoneId

/** What can be done with a task from a list. */
class TaskCardActions(
    val onOpen: (AgendaItem) -> Unit,
    val onComplete: (AgendaItem) -> Unit,
    val onReopen: (AgendaItem) -> Unit,
    /** "Not now": opens the snooze and postpone choices. */
    val onLater: (AgendaItem) -> Unit,
)

private val CardShape = RoundedCornerShape(18.dp)

/**
 * One occurrence of a task: tick it on the left, swipe right for the same, swipe left for "later", tap to
 * open. The time sits on the right, so a list reads like a schedule.
 */
@Composable
fun TaskCard(
    item: AgendaItem,
    category: Category?,
    today: LocalDate,
    actions: TaskCardActions,
    modifier: Modifier = Modifier,
    /** Adds the day under the time, for lists that mix days. */
    showDay: Boolean = false,
) {
    val colors = NudgeTheme.colors
    val shadow = if (colors.isDark) Modifier else Modifier.dropShadow(CardShape, Shadow(radius = 14.dp, color = colors.cardShadow, offset = DpOffset(0.dp, 4.dp)))
    val isOpen = item.state == AgendaState.OPEN

    // The tick gets its moment before the card leaves. If the card goes away first, completing still happens.
    var isCompleting by remember(item.key) { mutableStateOf(false) }
    val complete by rememberUpdatedState { actions.onComplete(item) }
    if (isCompleting) {
        val pending = remember { booleanArrayOf(true) }
        LaunchedEffect(Unit) {
            delay(COMPLETE_DELAY)
            if (pending[0]) { pending[0] = false; complete() }
        }
        DisposableEffect(Unit) { onDispose { if (pending[0]) { pending[0] = false; complete() } } }
    }
    val fade by animateFloatAsState(if (item.isClosed) 0.72f else 1f, label = "fade")

    Box(modifier.fillMaxWidth().then(shadow).clip(CardShape)) {
        SwipeActions(
            toEnd = if (isOpen) SwipeAction("Done", Icons.Rounded.Check, colors.done, colors.onDone) { isCompleting = true } else null,
            toStart = if (isOpen) SwipeAction("Later", Icons.Rounded.Schedule, colors.inset, colors.ink) { actions.onLater(item) } else null,
        ) {
            Row(
                Modifier.fillMaxWidth().background(colors.card, CardShape).border(1.dp, colors.cardBorder, CardShape)
                    .clickable(onClickLabel = "Open") { actions.onOpen(item) }.heightIn(min = 68.dp).padding(end = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.padding(start = 6.dp)) { Leading(item, isCompleting, onComplete = { isCompleting = true }, onReopen = { actions.onReopen(item) }) }
                Column(Modifier.weight(1f).padding(vertical = 12.dp).alpha(fade), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    val isStruck = isCompleting || item.state == AgendaState.DONE
                    Text(
                        item.task.title, style = MaterialTheme.typography.bodyLarge.medium(),
                        color = if (item.isClosed || isCompleting) colors.inkSecondary else colors.ink,
                        textDecoration = if (isStruck) TextDecoration.LineThrough else null, maxLines = 3, overflow = TextOverflow.Ellipsis,
                    )
                    MetaLine(item, category)
                }
                When(item, today, showDay, Modifier.padding(start = 12.dp).alpha(fade))
            }
        }
    }
}

@Composable
private fun Leading(item: AgendaItem, isCompleting: Boolean, onComplete: () -> Unit, onReopen: () -> Unit) {
    val colors = NudgeTheme.colors
    val title = item.task.title
    when (item.state) {
        AgendaState.OPEN -> CheckCircle(isCompleting, onComplete, "Complete $title", priority = item.task.priority, enabled = !isCompleting)
        AgendaState.DONE -> CheckCircle(true, onReopen, "Reopen $title", priority = item.task.priority)
        AgendaState.PLANNED -> Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Repeat, contentDescription = "Repeats later", tint = colors.inkFaint, modifier = Modifier.size(20.dp))
        }
        AgendaState.SKIPPED -> StateMark(colors.inset, colors.inkSecondary, MarkKind.DASH)
        AgendaState.MISSED -> StateMark(colors.inset, colors.inkSecondary, MarkKind.CROSS)
    }
}

@Composable
private fun MetaLine(item: AgendaItem, category: Category?) {
    val colors = NudgeTheme.colors
    val style = MaterialTheme.typography.bodySmall
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        val word = when (item.state) {
            AgendaState.SKIPPED -> "Skipped"
            AgendaState.MISSED -> "Missed"
            else -> when (item.task.priority) {
                Priority.URGENT -> "Urgent"
                Priority.HIGH -> "High"
                else -> null
            }
        }
        if (word != null) {
            val color = if (item.isClosed) colors.inkSecondary else colors.signalText
            Text(word, style = style.medium(), color = color, maxLines = 1)
        }
        if (category != null) {
            Row(Modifier.weight(1f, fill = false), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Dot(NudgeTheme.tone(category.color).fill, size = 7.dp)
                Text(category.name, style = style, color = colors.inkSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (item.task.isRepeating && item.state != AgendaState.PLANNED) MetaIcon(Icons.Rounded.Repeat, "Repeats")
        if (item.subtaskCount > 0) {
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                MetaIcon(Icons.Rounded.Checklist, "Checklist")
                Text("${item.subtasksDone}/${item.subtaskCount}", style = style.tabular(), color = colors.inkSecondary)
            }
        }
        if (item.noteCount > 0) MetaIcon(Icons.AutoMirrored.Rounded.Notes, "Has notes")
    }
}

@Composable
private fun MetaIcon(icon: ImageVector, description: String, tint: Color = NudgeTheme.colors.inkSecondary) =
    Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(15.dp))

@Composable
private fun When(item: AgendaItem, today: LocalDate, showDay: Boolean, modifier: Modifier) {
    val colors = NudgeTheme.colors
    val formats = LocalFormats.current
    if (item.task.due == null && item.state == AgendaState.OPEN) return
    val color = if (item.isOverdue) colors.signalText else colors.inkSecondary
    val style = MaterialTheme.typography.bodySmall.tabular()
    val snoozed = item.task.alert.snoozedUntil?.takeIf { item.state == AgendaState.OPEN }
    Column(modifier.widthIn(max = 116.dp), horizontalAlignment = Alignment.End) {
        val time = item.slot.time
        if (time != null) Text(formats.time(time), style = style.medium(), color = if (item.isOverdue) color else colors.ink, maxLines = 1)
        val hasDay = showDay || (item.isOverdue && item.slot.date != today)
        if (hasDay) {
            Text(formats.day(item.slot.date, today), style = style, color = color, maxLines = 1, textAlign = TextAlign.End)
        } else if (time == null) {
            Text("All day", style = style, color = color, maxLines = 1)
        }
        if (snoozed != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                MetaIcon(Icons.Rounded.Snooze, "Snoozed until")
                Text(formats.time(snoozed.atZone(ZoneId.systemDefault()).toLocalTime()), style = style, color = colors.inkSecondary, maxLines = 1)
            }
        }
    }
}

/** Long enough to see the tick, short enough not to wait for it. */
private const val COMPLETE_DELAY = 420L
