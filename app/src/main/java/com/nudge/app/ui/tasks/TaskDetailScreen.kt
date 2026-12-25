package com.nudge.app.ui.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.nudge.app.domain.format.Formats
import com.nudge.app.domain.format.ReminderText
import com.nudge.app.domain.model.LogEntry
import com.nudge.app.domain.model.Outcome
import com.nudge.app.domain.model.Priority
import com.nudge.app.domain.model.TaskStatus
import com.nudge.app.domain.reminder.AlertPlanner
import com.nudge.app.domain.task.TaskDraft
import com.nudge.app.ui.common.LocalFormats
import com.nudge.app.ui.components.ActionRow
import com.nudge.app.ui.components.ButtonKind
import com.nudge.app.ui.components.CheckCircle
import com.nudge.app.ui.components.DetailScaffold
import com.nudge.app.ui.components.Dot
import com.nudge.app.ui.components.Hairline
import com.nudge.app.ui.components.MarkKind
import com.nudge.app.ui.components.NudgeButton
import com.nudge.app.ui.components.NudgeCard
import com.nudge.app.ui.components.NudgeSheet
import com.nudge.app.ui.components.PlainField
import com.nudge.app.ui.components.RoundIconButton
import com.nudge.app.ui.components.SectionHeader
import com.nudge.app.ui.components.StateMark
import com.nudge.app.ui.components.TextAction
import com.nudge.app.ui.theme.NudgeTheme
import com.nudge.app.ui.theme.medium
import com.nudge.app.ui.theme.tabular
import java.time.Duration

@Composable
fun TaskDetailScreen(state: TaskDetailState, viewModel: TaskDetailViewModel, onBack: () -> Unit, onEdit: () -> Unit, onDuplicate: (TaskDraft) -> Unit) {
    if (state is TaskDetailState.Gone) LaunchedEffect(Unit) { onBack() }
    if (state !is TaskDetailState.Showing) {
        DetailScaffold(onBack) { }
        return
    }
    val task = state.details.task
    var isMenuOpen by remember { mutableStateOf(false) }
    var isLaterOpen by remember { mutableStateOf(false) }

    DetailScaffold(
        onBack,
        actions = {
            RoundIconButton(Icons.Rounded.Edit, "Edit", onEdit)
            RoundIconButton(Icons.Rounded.MoreVert, "More", { isMenuOpen = true })
        },
        footer = {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (task.isActive) {
                    NudgeButton("Later", { isLaterOpen = true }, Modifier.weight(1f), ButtonKind.SECONDARY)
                    NudgeButton("Complete", { viewModel.tasks.complete(task); onBack() }, Modifier.weight(1.6f), icon = Icons.Rounded.Check)
                } else {
                    NudgeButton("Open it again", { viewModel.tasks.reopen(task) }, Modifier.weight(1f), ButtonKind.SECONDARY)
                }
            }
        },
    ) {
        item(key = "header") { Header(state) }
        item(key = "when") { WhenCard(state, onEdit) }
        checklist(state, viewModel)
        notes(state, viewModel)
        history(state)
    }

    if (isMenuOpen) {
        NudgeSheet({ isMenuOpen = false }) { sheet ->
            fun choose(action: () -> Unit): () -> Unit = { sheet.close { isMenuOpen = false; action() } }
            if (task.isActive && task.due != null) {
                ActionRow(if (task.isRepeating) "Skip this time" else "Skip it", Icons.Rounded.EventBusy, choose { viewModel.tasks.skip(task); if (!task.isRepeating) onBack() })
            }
            ActionRow("Duplicate", Icons.Rounded.ContentCopy, choose { onDuplicate(viewModel.copy(state.details)) })
            ActionRow("Delete", Icons.Rounded.DeleteOutline, choose { viewModel.tasks.delete(task) }, color = NudgeTheme.colors.signalText)
        }
    }
    if (isLaterOpen) {
        LaterSheet(
            task, state.now.atZone(state.zone).toLocalDateTime(), state.settings.snoozeMinutes,
            LaterActions({ viewModel.tasks.snooze(task, it) }, { viewModel.tasks.postpone(task, it) }, { viewModel.tasks.skip(task); if (!task.isRepeating) onBack() }),
            onDismiss = { isLaterOpen = false },
        )
    }
}

@Composable
private fun Header(state: TaskDetailState.Showing) {
    val colors = NudgeTheme.colors
    val task = state.details.task
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            val style = MaterialTheme.typography.labelLarge
            state.category?.let { category ->
                Dot(NudgeTheme.tone(category.color).fill)
                Text(category.name, style = style, color = colors.inkSecondary)
                Text("\u00B7", style = style, color = colors.inkSecondary)
            }
            Text("${task.priority.label()} priority", style = style, color = if (task.priority >= Priority.HIGH && task.isActive) colors.signalText else colors.inkSecondary)
        }
        Text(
            task.title, style = MaterialTheme.typography.headlineMedium, color = if (task.isActive) colors.ink else colors.inkSecondary,
            textDecoration = if (task.status == TaskStatus.COMPLETED) TextDecoration.LineThrough else null,
            modifier = Modifier.padding(top = 8.dp).semantics { heading() },
        )
        if (task.description.isNotBlank()) {
            Text(task.description, style = MaterialTheme.typography.bodyLarge, color = colors.inkSecondary, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

/** When it is due and what Nudge is going to do about it. */
@Composable
private fun WhenCard(state: TaskDetailState.Showing, onEdit: () -> Unit) {
    val colors = NudgeTheme.colors
    val formats = LocalFormats.current
    val task = state.details.task
    val today = state.now.atZone(state.zone).toLocalDate()
    val policy = state.settings.alertPolicy
    val text = remember(formats, policy) { ReminderText(formats, policy) }
    NudgeCard(Modifier.fillMaxWidth(), onClick = onEdit, onClickLabel = "Edit") {
        Column(Modifier.padding(vertical = 8.dp)) {
            val due = task.due
            when {
                !task.isActive -> {
                    val at = (task.closedAt ?: task.updatedAt).atZone(state.zone)
                    val verb = if (task.status == TaskStatus.COMPLETED) "Completed" else "Skipped"
                    Fact(Icons.Rounded.Check, "$verb ${formats.day(at.toLocalDate(), today)}, ${formats.time(at.toLocalTime())}", color = if (task.status == TaskStatus.COMPLETED) colors.doneText else colors.ink)
                }
                due == null -> Fact(Icons.Rounded.Schedule, "No date", "Give it a date and Nudge will remind you.")
                else -> {
                    val isOverdue = AlertPlanner.isOverdue(due, state.now, state.zone)
                    val away = when {
                        due.date == today -> due.time?.let { "in " + formats.duration(Duration.between(state.now.atZone(state.zone).toLocalTime(), it).toMinutes().toInt().coerceAtLeast(1)) }
                        due.date == today.plusDays(1) -> null
                        else -> formats.countdown(due.date, today)
                    }
                    Fact(Icons.Rounded.Schedule, formats.slot(due, today), if (isOverdue) "Overdue" else away, color = if (isOverdue) colors.signalText else colors.ink)
                }
            }
            val rule = task.schedule?.recurrence
            if (rule != null) {
                val times = task.schedule.times.takeIf { it.size > 1 }?.let { "At " + formats.times(it) }
                Fact(Icons.Rounded.Repeat, formats.repeat(rule, task.schedule.startDate), times)
            }
            if (task.isActive && due != null) {
                val next = text.next(task, state.now, state.zone)
                val icon = if (next == null) Icons.Rounded.NotificationsNone else Icons.Rounded.NotificationsActive
                val heads = task.leadMinutes.takeIf { it.isNotEmpty() }?.sortedDescending()?.joinToString(postfix = ", and when it\u2019s due") { formats.lead(it) }
                Fact(icon, next ?: "No more reminders", listOfNotNull(heads, text.followUps(task)).joinToString("\n"))
            }
        }
    }
}

@Composable
private fun Fact(icon: ImageVector, title: String, text: String? = null, color: Color = NudgeTheme.colors.ink) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 9.dp)) {
        Icon(icon, contentDescription = null, tint = if (color == NudgeTheme.colors.ink) NudgeTheme.colors.inkSecondary else color, modifier = Modifier.padding(top = 1.dp).size(20.dp))
        Column(Modifier.padding(start = 14.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge.medium(), color = color)
            if (text != null) Text(text, style = MaterialTheme.typography.bodySmall, color = NudgeTheme.colors.inkSecondary, modifier = Modifier.padding(top = 1.dp))
        }
    }
}

private fun LazyListScope.checklist(state: TaskDetailState.Showing, viewModel: TaskDetailViewModel) {
    val items = state.details.subtasks
    item(key = "checklist") {
        val colors = NudgeTheme.colors
        Column {
            SectionHeader("Checklist") {
                if (items.isNotEmpty()) {
                    Text("${items.count { it.isDone }} of ${items.size}", style = MaterialTheme.typography.bodyMedium.tabular(), color = colors.inkSecondary, modifier = Modifier.padding(end = 4.dp))
                }
            }
            NudgeCard(Modifier.fillMaxWidth().padding(top = 4.dp), animatesSize = true) {
                items.forEach { item ->
                    Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        CheckCircle(item.isDone, { viewModel.toggle(item) }, item.title, size = 21.dp)
                        Text(
                            item.title, style = MaterialTheme.typography.bodyLarge, color = if (item.isDone) colors.inkSecondary else colors.ink,
                            textDecoration = if (item.isDone) TextDecoration.LineThrough else null, modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                        )
                        RoundIconButton(Icons.Rounded.Close, "Remove ${item.title}", { viewModel.deleteItem(item) }, tint = colors.inkSecondary, iconSize = 17.dp)
                    }
                    Hairline(inset = 54.dp)
                }
                AddLine("Add a step", viewModel::addItem)
            }
        }
    }
}

private fun LazyListScope.notes(state: TaskDetailState.Showing, viewModel: TaskDetailViewModel) {
    item(key = "notes") {
        val colors = NudgeTheme.colors
        val formats = LocalFormats.current
        val today = state.now.atZone(state.zone).toLocalDate()
        Column {
            SectionHeader("Notes")
            NudgeCard(Modifier.fillMaxWidth().padding(top = 4.dp), animatesSize = true) {
                state.details.notes.sortedBy { it.createdAt }.forEach { note ->
                    Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(vertical = 12.dp)) {
                            Text(note.text, style = MaterialTheme.typography.bodyLarge, color = colors.ink)
                            val at = note.createdAt.atZone(state.zone)
                            Text(
                                "${formats.day(at.toLocalDate(), today)}, ${formats.time(at.toLocalTime())}", style = MaterialTheme.typography.bodySmall,
                                color = colors.inkSecondary, modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                        RoundIconButton(Icons.Rounded.Close, "Delete note", { viewModel.deleteNote(note) }, tint = colors.inkSecondary, iconSize = 17.dp)
                    }
                    Hairline(inset = 18.dp)
                }
                AddLine("Add a note", viewModel::addNote, isMultiline = true)
            }
        }
    }
}

/** An always-ready input at the end of a list. */
@Composable
private fun AddLine(placeholder: String, onAdd: (String) -> Unit, isMultiline: Boolean = false) {
    val colors = NudgeTheme.colors
    var text by rememberSaveable { mutableStateOf("") }
    val submit = {
        if (text.isNotBlank()) onAdd(text)
        text = ""
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 18.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Add, contentDescription = null, tint = colors.inkSecondary, modifier = Modifier.size(22.dp))
        PlainField(
            text, { text = it }, placeholder, Modifier.weight(1f).padding(horizontal = 14.dp, vertical = 12.dp), singleLine = !isMultiline,
            imeAction = if (isMultiline) ImeAction.Default else ImeAction.Done, onImeAction = submit,
        )
        if (text.isNotBlank()) TextAction("Add", submit, color = colors.signalText)
    }
}

private fun LazyListScope.history(state: TaskDetailState.Showing) {
    val log = state.details.log.sortedByDescending { it.at }
    if (log.isEmpty()) return
    item(key = "history") {
        val colors = NudgeTheme.colors
        val formats = LocalFormats.current
        val today = state.now.atZone(state.zone).toLocalDate()
        var showsAll by rememberSaveable { mutableStateOf(false) }
        Column {
            SectionHeader("History")
            Text(tally(log), style = MaterialTheme.typography.bodySmall, color = colors.inkSecondary, modifier = Modifier.padding(start = 4.dp, bottom = 10.dp))
            NudgeCard(Modifier.fillMaxWidth(), animatesSize = true) {
                Column(Modifier.padding(vertical = 4.dp)) {
                    (if (showsAll) log else log.take(HISTORY_PREVIEW)).forEach { entry ->
                        Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                            Mark(entry.outcome)
                            Text(entry.outcome.label(), style = MaterialTheme.typography.bodyMedium.medium(), color = colors.ink, modifier = Modifier.weight(1f))
                            val at = entry.at.atZone(state.zone)
                            // Missed and skipped ones are about when it was due, not about when the app took note.
                            val text = entry.slot?.takeIf { entry.outcome == Outcome.MISSED }?.let { formats.slot(it, today) }
                                ?: "${formats.day(at.toLocalDate(), today)}, ${formats.time(at.toLocalTime())}"
                            Text(text, style = MaterialTheme.typography.bodySmall.tabular(), color = colors.inkSecondary)
                        }
                    }
                    if (log.size > HISTORY_PREVIEW) {
                        TextAction(if (showsAll) "Show less" else "Show all ${log.size}", { showsAll = !showsAll }, Modifier.padding(start = 6.dp), color = colors.inkSecondary)
                    }
                }
            }
        }
    }
}

@Composable
private fun Mark(outcome: Outcome) {
    val colors = NudgeTheme.colors
    when (outcome) {
        Outcome.COMPLETED -> StateMark(colors.done, colors.onDone, MarkKind.TICK, size = 20.dp)
        Outcome.MISSED -> StateMark(colors.signalSoft, colors.signalText, MarkKind.CROSS, size = 20.dp)
        Outcome.SKIPPED, Outcome.POSTPONED -> StateMark(colors.inset, colors.inkSecondary, MarkKind.DASH, size = 20.dp)
    }
}

private fun Outcome.label(): String = when (this) {
    Outcome.COMPLETED -> "Completed"
    Outcome.SKIPPED -> "Skipped"
    Outcome.MISSED -> "Missed"
    Outcome.POSTPONED -> "Postponed"
}

/** "Completed 12 times, missed twice" for everything that has happened so far. */
private fun tally(log: List<LogEntry>): String = Outcome.entries.mapNotNull { outcome ->
    val count = log.count { it.outcome == outcome }
    if (count == 0) null else "${outcome.label()} ${if (count == 1) "once" else Formats.plural(count, "time")}"
}.joinToString(", ").lowercase().replaceFirstChar(Char::uppercase)

private const val HISTORY_PREVIEW = 5
