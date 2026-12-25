@file:OptIn(ExperimentalMaterial3Api::class)

package com.nudge.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDialog
import androidx.compose.material3.TimePickerDialogDefaults
import androidx.compose.material3.TimePickerDisplayMode
import androidx.compose.material3.TimeInput
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nudge.app.ui.theme.NudgeTheme
import kotlinx.coroutines.launch
import java.time.LocalTime

/** Slides the sheet away before the caller removes it. */
fun interface SheetScope {
    fun close(then: () -> Unit)
}

/** The one bottom sheet style. Content receives [SheetScope.close] so that choices close it smoothly. */
@Composable
fun NudgeSheet(
    onDismiss: () -> Unit,
    title: String? = null,
    subtitle: String? = null,
    content: @Composable ColumnScope.(SheetScope) -> Unit,
) {
    val state = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))
    val scope = rememberCoroutineScope()
    val sheet = remember(state) { SheetScope { then -> scope.launch { state.hide() }.invokeOnCompletion { then() } } }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = NudgeTheme.colors.card,
        contentColor = NudgeTheme.colors.ink,
        tonalElevation = 0.dp,
        dragHandle = { SheetHandle() },
        contentWindowInsets = { WindowInsets(0) },
    ) {
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp)) {
            if (title != null) SheetTitle(title, subtitle)
            content(sheet)
        }
    }
}

@Composable
fun SheetHandle() {
    Box(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 8.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(width = 36.dp, height = 4.dp).clip(CircleShape).background(NudgeTheme.colors.inkFaint.copy(alpha = 0.7f)))
    }
}

@Composable
private fun SheetTitle(title: String, subtitle: String?) {
    Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 6.dp, bottom = 14.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, color = NudgeTheme.colors.ink, modifier = Modifier.semantics { heading() })
        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = NudgeTheme.colors.inkSecondary, modifier = Modifier.padding(top = 2.dp))
    }
}

/** For decisions that cannot be undone. */
@Composable
fun ConfirmDialog(
    title: String, text: String, confirmLabel: String, onConfirm: () -> Unit, onDismiss: () -> Unit, isDestructive: Boolean = true,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            NudgeButton(confirmLabel, { onDismiss(); onConfirm() }, kind = if (isDestructive) ButtonKind.DANGER else ButtonKind.PRIMARY)
        },
        dismissButton = { NudgeButton("Cancel", onDismiss, kind = ButtonKind.QUIET) },
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = { Text(text, style = MaterialTheme.typography.bodyMedium, color = NudgeTheme.colors.inkSecondary) },
        containerColor = NudgeTheme.colors.card,
        tonalElevation = 0.dp,
    )
}

/** Clock face or keyboard, whichever the user prefers. */
@Composable
fun TimeDialog(initial: LocalTime, is24Hour: Boolean, onConfirm: (LocalTime) -> Unit, onDismiss: () -> Unit, title: String = "Pick a time") {
    val state = rememberTimePickerState(initial.hour, initial.minute, is24Hour)
    var mode by remember { mutableStateOf(TimePickerDisplayMode.Picker) }
    TimePickerDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleSmall, color = NudgeTheme.colors.inkSecondary, modifier = Modifier.padding(bottom = 16.dp)) },
        modeToggleButton = {
            TimePickerDialogDefaults.DisplayModeToggle(
                onDisplayModeChange = { mode = if (mode == TimePickerDisplayMode.Picker) TimePickerDisplayMode.Input else TimePickerDisplayMode.Picker },
                displayMode = mode,
            )
        },
        confirmButton = { NudgeButton("OK", { onDismiss(); onConfirm(LocalTime.of(state.hour, state.minute)) }) },
        dismissButton = { NudgeButton("Cancel", onDismiss, kind = ButtonKind.QUIET) },
        containerColor = NudgeTheme.colors.card,
    ) {
        if (mode == TimePickerDisplayMode.Picker) TimePicker(state) else TimeInput(state)
    }
}

private enum class DurationUnit(val label: String, val minutes: Int, val max: Int) {
    MINUTES("Minutes", 1, 999), HOURS("Hours", 60, 99), DAYS("Days", 1440, 60)
}

/** A custom length of time, in minutes. */
@Composable
fun DurationDialog(title: String, initialMinutes: Int, onConfirm: (Int) -> Unit, onDismiss: () -> Unit, confirmLabel: String = "Set", allowDays: Boolean = true) {
    val start = when {
        allowDays && initialMinutes >= 1440 && initialMinutes % 1440 == 0 -> DurationUnit.DAYS
        initialMinutes >= 60 && initialMinutes % 60 == 0 -> DurationUnit.HOURS
        else -> DurationUnit.MINUTES
    }
    var unit by rememberSaveable { mutableStateOf(start) }
    var amount by rememberSaveable { mutableIntStateOf((initialMinutes / start.minutes).coerceAtLeast(1)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                NumberField(amount, { amount = it }, range = 1..unit.max, modifier = Modifier.fillMaxWidth())
                SegmentedChoice(
                    DurationUnit.entries.filter { allowDays || it != DurationUnit.DAYS }.map { it to it.label }, unit,
                    { unit = it; amount = amount.coerceIn(1, it.max) },
                )
            }
        },
        confirmButton = { NudgeButton(confirmLabel, { onDismiss(); onConfirm(amount * unit.minutes) }) },
        dismissButton = { NudgeButton("Cancel", onDismiss, kind = ButtonKind.QUIET) },
        containerColor = NudgeTheme.colors.card,
        tonalElevation = 0.dp,
    )
}

/** Lays out sheet choices side by side with consistent spacing. */
@Composable
fun SheetRow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Row(modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { content() }
}
