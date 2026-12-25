package com.nudge.app.ui.tasks

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Timelapse
import androidx.compose.material.icons.rounded.Vibration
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.nudge.app.domain.format.ReminderText
import com.nudge.app.domain.model.Priority
import com.nudge.app.domain.model.Slot
import com.nudge.app.domain.reminder.AlertPlanner
import com.nudge.app.domain.task.DraftItem
import com.nudge.app.domain.task.TaskDraft
import com.nudge.app.reminders.SoundCatalog
import com.nudge.app.ui.common.LocalFormats
import com.nudge.app.ui.components.ButtonKind
import com.nudge.app.ui.components.ChoiceChip
import com.nudge.app.ui.components.CloseButton
import com.nudge.app.ui.components.ConfirmDialog
import com.nudge.app.ui.components.DetailScaffold
import com.nudge.app.ui.components.Hairline
import com.nudge.app.ui.components.NavigationRow
import com.nudge.app.ui.components.NudgeButton
import com.nudge.app.ui.components.NudgeCard
import com.nudge.app.ui.components.PlainField
import com.nudge.app.ui.components.RoundIconButton
import com.nudge.app.ui.components.SectionHeader
import com.nudge.app.ui.components.SegmentedChoice
import com.nudge.app.ui.components.SoundSheet
import com.nudge.app.ui.components.TextAction
import com.nudge.app.ui.components.VibrationSheet
import com.nudge.app.ui.components.WhenSheet
import com.nudge.app.ui.theme.NudgeTheme
import java.time.Instant

private enum class Picker { WHEN, REPEAT, LEAD, FOLLOW_UP, SOUND, VIBRATION }

@Composable
fun TaskEditorScreen(state: TaskEditorState?, viewModel: TaskEditorViewModel, onClose: () -> Unit) {
    if (state == null) {
        DetailScaffold(onClose) { }
        return
    }
    val draft = state.draft
    var picker by remember { mutableStateOf<Picker?>(null) }
    var isLeaving by remember { mutableStateOf(false) }
    // Extra options start open when there is something in them.
    var showsMore by rememberSaveable {
        mutableStateOf(!state.isNew || draft.checklist.isNotEmpty() || draft.repeatMinutes != null || draft.sound != null || draft.vibration != null)
    }
    val leave = { if (state.isChanged) isLeaving = true else onClose() }
    val save = {
        viewModel.save()
        onClose()
    }
    BackHandler(enabled = state.isChanged) { isLeaving = true }

    DetailScaffold(
        leave,
        title = if (state.isNew) "New task" else "Edit task",
        navigation = { CloseButton(leave) },
        actions = { NudgeButton("Save", save, Modifier.padding(end = 8.dp), enabled = draft.isSavable, isCompact = true) },
    ) {
        // One item on purpose: list items leave the screen when scrolled away and would take the keyboard with them.
        item {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                TitleFields(draft, state.isNew, viewModel::change)
                WhenCard(state) { picker = it }
                PrioritySection(state, viewModel::change)
                CategorySection(state, viewModel::change)
                if (showsMore) {
                    ChecklistSection(draft, viewModel::change)
                    BehaviourSection(state) { picker = it }
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        NudgeButton("Checklist, sound and follow-ups", { showsMore = true }, kind = ButtonKind.QUIET, icon = Icons.Rounded.ExpandMore)
                    }
                }
            }
        }
    }

    Pickers(picker, state, viewModel::change) { picker = null }
    if (isLeaving) {
        ConfirmDialog(
            "Discard changes?", if (state.isNew) "This task has not been saved yet." else "Your changes have not been saved yet.", "Discard",
            onConfirm = onClose, onDismiss = { isLeaving = false },
        )
    }
}

@Composable
private fun TitleFields(draft: TaskDraft, isNew: Boolean, change: ((TaskDraft) -> TaskDraft) -> Unit) {
    val focus = remember { FocusRequester() }
    if (isNew && draft.title.isEmpty()) LaunchedEffect(Unit) { focus.requestFocus() }
    Column(Modifier.padding(horizontal = 4.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PlainField(
            draft.title, { text -> change { it.copy(title = text.replace('\n', ' ')) } }, "What do you want to remember?", Modifier.focusRequester(focus),
            style = MaterialTheme.typography.headlineSmall, imeAction = ImeAction.Next, maxLength = 300,
        )
        PlainField(draft.description, { text -> change { it.copy(description = text) } }, "Add details")
    }
}

@Composable
private fun WhenCard(state: TaskEditorState, open: (Picker) -> Unit) {
    val formats = LocalFormats.current
    val draft = state.draft
    val today = state.now.toLocalDate()
    NudgeCard(Modifier.fillMaxWidth()) {
        val date = draft.date
        val times = draft.times.sorted()
        NavigationRow(
            when {
                date == null -> "No date"
                times.size == 1 -> formats.slot(Slot(date, times.single()), today)
                else -> formats.day(date, today)
            },
            { open(Picker.WHEN) },
            text = when {
                date == null -> "Tap to pick a day and time"
                times.isEmpty() -> "All day, reminds you at ${formats.time(state.settings.allDayTime)}"
                times.size > 1 -> formats.times(times)
                else -> null
            },
            icon = Icons.Rounded.Schedule,
        )
        if (date != null) {
            Hairline(inset = 56.dp)
            NavigationRow(draft.recurrence?.let { formats.repeat(it, date) } ?: "Doesn\u2019t repeat", { open(Picker.REPEAT) }, icon = Icons.Rounded.Repeat)
            Hairline(inset = 56.dp)
            NavigationRow(
                if (draft.leadMinutes.isEmpty()) "No heads-up" else "Heads-up", { open(Picker.LEAD) },
                text = draft.leadMinutes.sortedDescending().joinToString { formats.lead(it) }.ifEmpty { null }, icon = Icons.Rounded.NotificationsActive,
            )
        }
    }
}

@Composable
private fun PrioritySection(state: TaskEditorState, change: ((TaskDraft) -> TaskDraft) -> Unit) {
    val formats = LocalFormats.current
    val policy = state.settings.alertPolicy
    val explainer = remember(formats, policy) { ReminderText(formats, policy) }
    Column {
        SectionHeader("Priority")
        SegmentedChoice(Priority.entries.map { it to it.label() }, state.draft.priority, { priority -> change { it.copy(priority = priority) } })
        val interval = followUpInterval(state, ignoringOwn = false)
        Text(
            when {
                state.draft.date == null -> "Without a date there is nothing to remind you of yet."
                state.draft.priority == Priority.URGENT && state.settings.fullScreenUrgent -> "Rings like an alarm, over the lock screen. " + explainer.followUps(interval)
                else -> explainer.followUps(interval)
            } + if (state.draft.date == null) "" else ".",
            style = MaterialTheme.typography.bodySmall, color = NudgeTheme.colors.inkSecondary, modifier = Modifier.padding(start = 4.dp, top = 8.dp, end = 4.dp),
        )
    }
}

/** What the follow-up interval would be for this draft, using the same rules as the reminder engine. */
private fun followUpInterval(state: TaskEditorState, ignoringOwn: Boolean): Int {
    val draft = if (ignoringOwn) state.draft.copy(repeatMinutes = null) else state.draft
    val task = draft.toNewTask(Instant.EPOCH, 0).let { task -> task.copy(due = draft.date?.let { Slot(it, draft.times.firstOrNull()) }) }
    return AlertPlanner.repeatInterval(task, state.settings.alertPolicy)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategorySection(state: TaskEditorState, change: ((TaskDraft) -> TaskDraft) -> Unit) {
    val selected = state.draft.categoryId ?: state.categories.firstOrNull()?.id
    Column {
        SectionHeader("Category")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            state.categories.forEach { category ->
                ChoiceChip(category.name, category.id == selected, { change { it.copy(categoryId = category.id) } }, dot = NudgeTheme.tone(category.color).fill)
            }
        }
    }
}

@Composable
private fun ChecklistSection(draft: TaskDraft, change: ((TaskDraft) -> TaskDraft) -> Unit) {
    val colors = NudgeTheme.colors
    var focusKey by remember { mutableStateOf<Int?>(null) }
    fun addAfter(index: Int) = change { current ->
        val item = DraftItem(key = (current.checklist.maxOfOrNull { it.key } ?: 0) + 1, title = "")
        focusKey = item.key
        current.copy(checklist = current.checklist.toMutableList().apply { add(index, item) })
    }
    Column {
        SectionHeader("Checklist")
        NudgeCard(Modifier.fillMaxWidth(), animatesSize = true) {
            val focusManager = LocalFocusManager.current
            draft.checklist.forEachIndexed { index, item ->
                val focus = remember(item.key) { FocusRequester() }
                if (focusKey == item.key) LaunchedEffect(item.key) { focus.requestFocus(); focusKey = null }
                Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).padding(start = 18.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    PlainField(
                        item.title, { text -> change { d -> d.copy(checklist = d.checklist.map { if (it.key == item.key) it.copy(title = text) else it }) } },
                        "Step ${index + 1}", Modifier.weight(1f).focusRequester(focus), singleLine = true, imeAction = ImeAction.Next,
                        onImeAction = { if (item.title.isBlank()) focusManager.clearFocus() else addAfter(index + 1) }, maxLength = 200,
                    )
                    RoundIconButton(
                        Icons.Rounded.Close, "Remove step ${index + 1}", { change { d -> d.copy(checklist = d.checklist.filter { it.key != item.key }) } },
                        tint = colors.inkSecondary, iconSize = 17.dp,
                    )
                }
                Hairline(inset = 18.dp)
            }
            Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Add, contentDescription = null, tint = colors.inkSecondary, modifier = Modifier.padding(start = 12.dp).size(22.dp))
                TextAction("Add a step", { addAfter(draft.checklist.size) })
            }
        }
    }
}

@Composable
private fun BehaviourSection(state: TaskEditorState, open: (Picker) -> Unit) {
    val formats = LocalFormats.current
    val context = LocalContext.current
    val draft = state.draft
    Column {
        SectionHeader("How it reminds you")
        NudgeCard(Modifier.fillMaxWidth()) {
            val interval = followUpInterval(state, ignoringOwn = false)
            NavigationRow("If you miss it", { open(Picker.FOLLOW_UP) }, value = everyText(formats, interval), icon = Icons.Rounded.Timelapse)
            Hairline(inset = 56.dp)
            NavigationRow("Sound", { open(Picker.SOUND) }, value = SoundCatalog.label(context, draft.sound ?: state.settings.soundFor(draft.priority)), icon = Icons.Rounded.MusicNote)
            Hairline(inset = 56.dp)
            NavigationRow(
                "Vibration", { open(Picker.VIBRATION) }, value = ReminderText.label(draft.vibration ?: state.settings.vibrationFor(draft.priority)), icon = Icons.Rounded.Vibration,
            )
        }
    }
}

@Composable
private fun Pickers(picker: Picker?, state: TaskEditorState, change: ((TaskDraft) -> TaskDraft) -> Unit, onDismiss: () -> Unit) {
    val formats = LocalFormats.current
    val draft = state.draft
    val start = draft.date ?: state.now.toLocalDate()
    when (picker) {
        Picker.WHEN -> WhenSheet(
            "When?", draft.date, draft.times, state.now,
            onConfirm = { date, times -> change { if (date == null) it.copy(date = null, times = emptyList(), recurrence = null) else it.copy(date = date, times = times) } },
            onDismiss = onDismiss,
        )
        Picker.REPEAT -> RepeatSheet(draft.recurrence, start, state.now, { rule -> change { it.copy(recurrence = rule) } }, onDismiss)
        Picker.LEAD -> LeadSheet(draft.leadMinutes, { leads -> change { it.copy(leadMinutes = leads) } }, onDismiss)
        Picker.FOLLOW_UP -> FollowUpSheet(
            draft.repeatMinutes, everyText(formats, followUpInterval(state, ignoringOwn = true)), { minutes -> change { it.copy(repeatMinutes = minutes) } }, onDismiss,
        )
        Picker.SOUND -> SoundSheet("Sound", draft.sound, { sound -> change { it.copy(sound = sound) } }, onDismiss, default = state.settings.soundFor(draft.priority))
        Picker.VIBRATION -> VibrationSheet(
            "Vibration", draft.vibration, { style -> change { it.copy(vibration = style) } }, onDismiss, default = state.settings.vibrationFor(draft.priority),
        )
        null -> Unit
    }
}
