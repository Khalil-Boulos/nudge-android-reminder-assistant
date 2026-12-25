package com.nudge.app.ui.habits

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nudge.app.di.AppContainer
import com.nudge.app.domain.habit.HabitDraft
import com.nudge.app.domain.habit.ScheduleKind
import com.nudge.app.ui.common.LocalFormats
import com.nudge.app.ui.components.BoxedField
import com.nudge.app.ui.components.CloseButton
import com.nudge.app.ui.components.ColorChoice
import com.nudge.app.ui.components.ConfirmDialog
import com.nudge.app.ui.components.DetailScaffold
import com.nudge.app.ui.components.IconCatalog
import com.nudge.app.ui.components.IconChoice
import com.nudge.app.ui.components.NudgeButton
import com.nudge.app.ui.components.NudgeCard
import com.nudge.app.ui.components.NumberField
import com.nudge.app.ui.components.PlainField
import com.nudge.app.ui.components.SectionHeader
import com.nudge.app.ui.components.SegmentedChoice
import com.nudge.app.ui.components.TimeDialog
import com.nudge.app.ui.components.ValueChip
import com.nudge.app.ui.tasks.WeekdayPicker
import com.nudge.app.ui.theme.NudgeTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalTime

data class HabitEditorState(val original: HabitDraft, val draft: HabitDraft, val isNew: Boolean)

class HabitEditorViewModel(private val container: AppContainer, private val habitId: Long?, start: HabitDraft?, private val saved: SavedStateHandle) : ViewModel() {

    private val _state = MutableStateFlow<HabitEditorState?>(null)
    val state: StateFlow<HabitEditorState?> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val original = habitId?.let { id -> container.habits.find(id)?.let { HabitDraft.of(it.habit) } } ?: HabitDraft()
            _state.value = HabitEditorState(original, saved.get<String>(DRAFT)?.let(HabitDraft::fromJson) ?: start ?: original, habitId == null)
        }
    }

    fun change(block: (HabitDraft) -> HabitDraft) {
        val current = _state.value ?: return
        val draft = block(current.draft)
        saved[DRAFT] = draft.toJson()
        _state.value = current.copy(draft = draft)
    }

    fun save() {
        val draft = _state.value?.draft?.takeIf { it.isSavable } ?: return
        container.scope.launch {
            if (habitId == null) {
                container.habitActions.create(draft.toHabit(container.clock.today(), container.clock.now()))
                container.messages.show("${draft.name.trim()} added")
            } else {
                container.habitActions.edit(habitId) { draft.applyTo(it) }
                container.messages.show("Saved")
            }
        }
    }

    private companion object {
        const val DRAFT = "draft"
    }
}

@Composable
fun HabitEditorScreen(state: HabitEditorState?, viewModel: HabitEditorViewModel, onClose: () -> Unit) {
    if (state == null) {
        DetailScaffold(onClose) { }
        return
    }
    val draft = state.draft
    var isLeaving by remember { mutableStateOf(false) }
    val isChanged = draft != state.original
    val leave = { if (isChanged) isLeaving = true else onClose() }
    BackHandler(enabled = isChanged) { isLeaving = true }

    DetailScaffold(
        leave, title = if (state.isNew) "New habit" else "Edit habit", navigation = { CloseButton(leave) },
        actions = { NudgeButton("Save", { viewModel.save(); onClose() }, Modifier.padding(end = 8.dp), enabled = draft.isSavable, isCompact = true) },
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                val focus = remember { FocusRequester() }
                if (state.isNew && draft.name.isEmpty()) LaunchedEffect(Unit) { focus.requestFocus() }
                PlainField(
                    draft.name, { text -> viewModel.change { it.copy(name = text.replace('\n', ' ')) } }, "What do you want to do regularly?",
                    Modifier.padding(horizontal = 4.dp, vertical = 8.dp).focusRequester(focus), style = MaterialTheme.typography.headlineSmall, imeAction = ImeAction.Done, maxLength = 80,
                )
                ScheduleSection(draft, viewModel::change)
                GoalSection(draft, viewModel::change)
                ReminderSection(draft, viewModel::change)
                Column {
                    SectionHeader("Look")
                    NudgeCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            ColorChoice(draft.tone, { color -> viewModel.change { it.copy(color = color.name) } })
                            IconChoice(IconCatalog.habits, draft.icon, draft.tone, { icon -> viewModel.change { it.copy(icon = icon) } })
                        }
                    }
                }
            }
        }
    }
    if (isLeaving) {
        ConfirmDialog("Discard changes?", "What you entered has not been saved yet.", "Discard", onConfirm = onClose, onDismiss = { isLeaving = false })
    }
}

@Composable
private fun ScheduleSection(draft: HabitDraft, change: ((HabitDraft) -> HabitDraft) -> Unit) {
    val colors = NudgeTheme.colors
    Column {
        SectionHeader("How often")
        NudgeCard(Modifier.fillMaxWidth(), animatesSize = true) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                SegmentedChoice(
                    listOf(ScheduleKind.DAILY to "Daily", ScheduleKind.ON_DAYS to "On days", ScheduleKind.PER_WEEK to "Weekly", ScheduleKind.EVERY_N_DAYS to "Interval"),
                    draft.kind, { kind -> change { it.copy(kind = kind) } },
                )
                val text = when (draft.kind) {
                    ScheduleKind.DAILY -> "Every single day"
                    ScheduleKind.ON_DAYS -> {
                        WeekdayPicker(draft.days, { days -> if (days.isNotEmpty()) change { it.copy(days = days) } })
                        "Only on the days you pick"
                    }
                    ScheduleKind.PER_WEEK -> {
                        NumberField(draft.timesPerWeek, { times -> change { it.copy(timesPerWeek = times) } }, 1..7, Modifier.fillMaxWidth(), label = "Times a week")
                        if (draft.timesPerWeek == 1) "Once a week, on any day" else "Times a week, on any days you like"
                    }
                    ScheduleKind.EVERY_N_DAYS -> {
                        NumberField(draft.interval, { days -> change { it.copy(interval = days) } }, 2..30, Modifier.fillMaxWidth(), label = "Days between")
                        "Every ${draft.interval} days, starting on the first day"
                    }
                }
                Text(text, style = MaterialTheme.typography.bodySmall, color = colors.inkSecondary)
            }
        }
    }
}

@Composable
private fun GoalSection(draft: HabitDraft, change: ((HabitDraft) -> HabitDraft) -> Unit) {
    Column {
        SectionHeader("Goal for a day")
        NudgeCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                NumberField(draft.target, { target -> change { it.copy(target = target) } }, 1..999, Modifier.fillMaxWidth(), label = "Goal")
                BoxedField(draft.unit, { unit -> change { it.copy(unit = unit) } }, "Unit, e.g. glasses or minutes", maxLength = 24)
                Text(
                    if (draft.target == 1) "One check-in completes the day." else "Each check-in adds one. The day is done at ${draft.target} ${draft.unit.trim()}".trim() + ".",
                    style = MaterialTheme.typography.bodySmall, color = NudgeTheme.colors.inkSecondary, modifier = Modifier.align(Alignment.CenterHorizontally),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReminderSection(draft: HabitDraft, change: ((HabitDraft) -> HabitDraft) -> Unit) {
    val formats = LocalFormats.current
    var isAdding by remember { mutableStateOf(false) }
    var replacing by remember { mutableStateOf<LocalTime?>(null) }
    Column {
        SectionHeader("Reminders")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            draft.reminderTimes.sorted().forEach { time ->
                ValueChip(formats.time(time), Icons.Rounded.Schedule, { replacing = time }, onClear = { change { it.copy(reminderTimes = it.reminderTimes - time) } })
            }
            ValueChip(if (draft.reminderTimes.isEmpty()) "Add a time" else "Another time", Icons.Rounded.Add, { isAdding = true }, isSet = false)
        }
        Text(
            if (draft.reminderTimes.isEmpty()) "Without a time, the habit waits quietly in the app." else "Once it\u2019s done for the day, the rest stay quiet.",
            style = MaterialTheme.typography.bodySmall, color = NudgeTheme.colors.inkSecondary, modifier = Modifier.padding(start = 4.dp, top = 8.dp),
        )
    }
    val old = replacing
    if (isAdding || old != null) {
        TimeDialog(
            old ?: draft.reminderTimes.maxOrNull()?.takeIf { it.hour < 22 }?.plusHours(2) ?: LocalTime.of(9, 0), formats.is24Hour,
            onConfirm = { time -> change { it.copy(reminderTimes = (it.reminderTimes - listOfNotNull(old).toSet() + time).distinct().sorted()) } },
            onDismiss = { isAdding = false; replacing = null },
        )
    }
}
