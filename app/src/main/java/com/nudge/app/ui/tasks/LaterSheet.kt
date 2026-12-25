package com.nudge.app.ui.tasks

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.NextWeek
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Weekend
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nudge.app.domain.model.Slot
import com.nudge.app.domain.model.Task
import com.nudge.app.domain.task.PostponeOption
import com.nudge.app.ui.common.LocalFormats
import com.nudge.app.ui.components.ActionRow
import com.nudge.app.ui.components.ChoiceChip
import com.nudge.app.ui.components.DurationDialog
import com.nudge.app.ui.components.Hairline
import com.nudge.app.ui.components.NudgeSheet
import com.nudge.app.ui.components.WhenSheet
import com.nudge.app.ui.theme.NudgeTheme
import java.time.LocalDateTime

/** Everything "not now" can mean for a task: snooze it, move it, or let it go this time. */
class LaterActions(val onSnooze: (Int) -> Unit, val onPostpone: (Slot) -> Unit, val onSkip: () -> Unit)

@Composable
fun LaterSheet(task: Task, now: LocalDateTime, defaultSnooze: Int, actions: LaterActions, onDismiss: () -> Unit) {
    val formats = LocalFormats.current
    val due = task.due?.let { "Due " + formats.slotInSentence(it, now.toLocalDate()) }
    NudgeSheet(onDismiss, title = task.title, subtitle = due) { sheet ->
        LaterOptions(
            task, now, defaultSnooze,
            LaterActions(
                onSnooze = { minutes -> sheet.close { onDismiss(); actions.onSnooze(minutes) } },
                onPostpone = { slot -> sheet.close { onDismiss(); actions.onPostpone(slot) } },
                onSkip = { sheet.close { onDismiss(); actions.onSkip() } },
            ),
        )
    }
}

@Composable
fun LaterOptions(task: Task, now: LocalDateTime, defaultSnooze: Int, actions: LaterActions) {
    val formats = LocalFormats.current
    val today = now.toLocalDate()
    var isChoosingSnooze by remember { mutableStateOf(false) }
    var isChoosingDate by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth()) {
        if (task.due != null && task.due.date <= today) {
            Label("Remind me in")
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                (SNOOZES + defaultSnooze).distinct().sorted().forEach { minutes ->
                    ChoiceChip(formats.duration(minutes), isSelected = false, onClick = { actions.onSnooze(minutes) })
                }
                ChoiceChip("Custom", isSelected = false, onClick = { isChoosingSnooze = true })
            }
            Hairline(Modifier.padding(vertical = 8.dp))
        }
        Label(if (task.due == null) "Give it a date" else "Move it to")
        PostponeOption.forTask(task, now).forEach { option ->
            ActionRow(option.label, option.icon(), { actions.onPostpone(option.to) }, value = formats.slot(option.to, today).takeIf { it != option.label })
        }
        ActionRow("Pick a date and time", Icons.Rounded.CalendarMonth, { isChoosingDate = true })
        if (task.due != null) {
            Hairline(Modifier.padding(vertical = 8.dp))
            ActionRow(
                if (task.isRepeating) "Skip this time" else "Skip it", Icons.Rounded.EventBusy, actions.onSkip,
                text = if (task.isRepeating) "Comes back as scheduled" else "Closes the task without marking it done",
            )
        }
    }

    if (isChoosingSnooze) {
        DurationDialog("Remind me in", defaultSnooze, actions.onSnooze, { isChoosingSnooze = false }, confirmLabel = "Snooze")
    }
    if (isChoosingDate) {
        WhenSheet(
            title = "Move it to", initialDate = task.due?.date?.let { maxOf(it, today) } ?: today, initialTimes = listOfNotNull(task.due?.time), now = now,
            allowNoDate = false, allowSeveralTimes = false,
            onConfirm = { date, times -> if (date != null) actions.onPostpone(Slot(date, times.firstOrNull())) }, onDismiss = { isChoosingDate = false },
        )
    }
}

@Composable
private fun Label(text: String) =
    Text(text, style = MaterialTheme.typography.labelLarge, color = NudgeTheme.colors.inkSecondary, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp))

private fun PostponeOption.icon() = when (label) {
    "Later today" -> Icons.Rounded.Schedule
    "This evening" -> Icons.Rounded.NightsStay
    "Tomorrow" -> Icons.Rounded.WbSunny
    "This weekend" -> Icons.Rounded.Weekend
    else -> Icons.AutoMirrored.Rounded.NextWeek
}

private val SNOOZES = listOf(5, 10, 15, 30, 60)
