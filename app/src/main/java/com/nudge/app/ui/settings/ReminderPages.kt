package com.nudge.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nudge.app.domain.format.Formats
import com.nudge.app.domain.format.ReminderText
import com.nudge.app.domain.model.Priority
import com.nudge.app.domain.model.VibrationStyle
import com.nudge.app.domain.settings.Settings
import com.nudge.app.platform.SystemScreens
import com.nudge.app.reminders.SoundCatalog
import com.nudge.app.ui.common.LocalFormats
import com.nudge.app.ui.common.rememberReminderHealth
import com.nudge.app.ui.components.ChoiceChip
import com.nudge.app.ui.components.DetailScaffold
import com.nudge.app.ui.components.DurationDialog
import com.nudge.app.ui.components.Hairline
import com.nudge.app.ui.components.NavigationRow
import com.nudge.app.ui.components.NudgeSheet
import com.nudge.app.ui.components.OptionRow
import com.nudge.app.ui.components.SegmentedChoice
import com.nudge.app.ui.components.SoundSheet
import com.nudge.app.ui.components.SwitchRow
import com.nudge.app.ui.components.TimeDialog
import com.nudge.app.ui.components.VibrationSheet
import com.nudge.app.ui.tasks.FollowUpSheet
import com.nudge.app.ui.tasks.LeadSheet
import com.nudge.app.ui.tasks.everyText
import com.nudge.app.ui.tasks.label
import com.nudge.app.ui.theme.NudgeTheme
import java.time.LocalTime

/** What a new reminder looks like when the user says nothing about it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NewRemindersPage(state: SettingsState, viewModel: SettingsViewModel, onBack: () -> Unit) {
    val settings = state.settings
    val formats = LocalFormats.current
    var isPickingLead by remember { mutableStateOf(false) }
    var isPickingTime by remember { mutableStateOf(false) }
    var isPickingSnooze by remember { mutableStateOf(false) }
    DetailScaffold(onBack, title = "New reminders", spacing = 16.dp) {
        item {
            Group("Priority", note = "Used when you don\u2019t say how important something is.") {
                SegmentedChoice(Priority.entries.map { it to it.label() }, settings.defaultPriority, { priority -> viewModel.change { it.copy(defaultPriority = priority) } }, Modifier.padding(14.dp))
            }
        }
        item {
            Group("Category", note = "Automatic goes by the words you use and by how you filed similar tasks before.") {
                FlowRow(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceChip("Automatic", settings.defaultCategoryId == null, { viewModel.change { it.copy(defaultCategoryId = null) } })
                    state.categories.forEach { category ->
                        ChoiceChip(category.name, settings.defaultCategoryId == category.id, { viewModel.change { it.copy(defaultCategoryId = category.id) } }, dot = NudgeTheme.tone(category.color).fill)
                    }
                }
            }
        }
        item {
            Group("Snooze for", note = "The length of the Snooze button on a notification.") {
                FlowRow(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    (listOf(5, 10, 15, 30) + settings.snoozeMinutes).distinct().sorted().forEach { minutes ->
                        ChoiceChip(formats.duration(minutes), settings.snoozeMinutes == minutes, { viewModel.change { it.copy(snoozeMinutes = minutes) } })
                    }
                    ChoiceChip("Custom", false, { isPickingSnooze = true })
                }
            }
        }
        item {
            Group("Timing") {
                val leads = settings.defaultLeadMinutes
                NavigationRow("Heads-up", { isPickingLead = true }, text = if (leads.isEmpty()) "Only at the due time" else leads.sortedDescending().joinToString(transform = formats::lead))
                Hairline(inset = 18.dp)
                NavigationRow("Tasks without a time", { isPickingTime = true }, text = "When to remind you on the day", value = formats.time(settings.allDayTime))
            }
        }
    }
    if (isPickingLead) LeadSheet(settings.defaultLeadMinutes, { leads -> viewModel.change { it.copy(defaultLeadMinutes = leads) } }, { isPickingLead = false })
    if (isPickingTime) TimeDialog(settings.allDayTime, formats.is24Hour, { time -> viewModel.change { it.copy(allDayTime = time) } }, { isPickingTime = false })
    if (isPickingSnooze) DurationDialog("Snooze for", settings.snoozeMinutes, { minutes -> viewModel.change { it.copy(snoozeMinutes = minutes) } }, { isPickingSnooze = false }, allowDays = false)
}

private sealed interface FollowUpPicker {
    data class Interval(val priority: Priority) : FollowUpPicker
    data object AllDay : FollowUpPicker
    data object Limit : FollowUpPicker
    data object QuietStart : FollowUpPicker
    data object QuietEnd : FollowUpPicker
}

/** What happens when a reminder is ignored. */
@Composable
fun FollowUpsPage(settings: Settings, viewModel: SettingsViewModel, onBack: () -> Unit) {
    val formats = LocalFormats.current
    var picker by remember { mutableStateOf<FollowUpPicker?>(null) }
    DetailScaffold(onBack, title = "If you miss one", spacing = 16.dp) {
        item {
            Group(note = "Overdue tasks stay on your dashboard either way, until you complete, move or skip them.") {
                SwitchRow("Remind me until it\u2019s done", settings.repeatUntilDone, { isOn -> viewModel.change { it.copy(repeatUntilDone = isOn) } }, text = "Nudge comes back when you don\u2019t react")
            }
        }
        if (settings.repeatUntilDone) {
            item {
                Group("How often") {
                    Priority.entries.reversed().forEach { priority ->
                        NavigationRow(priority.label(), { picker = FollowUpPicker.Interval(priority) }, value = everyText(formats, settings.repeatMinutesFor(priority)))
                        Hairline(inset = 18.dp)
                    }
                    NavigationRow("Tasks without a time", { picker = FollowUpPicker.AllDay }, value = everyText(formats, settings.allDayRepeatMinutes))
                }
            }
            item {
                Group("Limit") { NavigationRow("Give up after", { picker = FollowUpPicker.Limit }, value = limitText(settings.maxRepeats)) }
            }
            item {
                Group("Quiet hours", note = "Only follow-ups wait. A reminder you set for the night still arrives at its time.") {
                    SwitchRow("Hold back at night", settings.quietHoursEnabled, { isOn -> viewModel.change { it.copy(quietHoursEnabled = isOn) } }, text = "Follow-ups wait until the morning")
                    if (settings.quietHoursEnabled) {
                        Hairline(inset = 18.dp)
                        NavigationRow("From", { picker = FollowUpPicker.QuietStart }, value = formats.time(settings.quietStart))
                        Hairline(inset = 18.dp)
                        NavigationRow("Until", { picker = FollowUpPicker.QuietEnd }, value = formats.time(settings.quietEnd))
                        Hairline(inset = 18.dp)
                        SwitchRow("Except when it\u2019s urgent", settings.urgentIgnoresQuietHours, { isOn -> viewModel.change { it.copy(urgentIgnoresQuietHours = isOn) } }, text = "Urgent reminders keep coming at night")
                    }
                }
            }
        }
    }
    val close = { picker = null }
    when (val open = picker) {
        is FollowUpPicker.Interval -> FollowUpSheet(
            settings.repeatMinutesFor(open.priority), null, { minutes -> viewModel.change { it.copy(repeatMinutes = it.repeatMinutes + (open.priority to (minutes ?: 0))) } }, close,
            title = "${open.priority.label()} priority",
        )
        FollowUpPicker.AllDay -> FollowUpSheet(settings.allDayRepeatMinutes, null, { minutes -> viewModel.change { it.copy(allDayRepeatMinutes = minutes ?: 0) } }, close, title = "Tasks without a time")
        FollowUpPicker.Limit -> NudgeSheet(close, title = "Give up after") { sheet ->
            (listOf(0, 3, 5, 10, 20) + settings.maxRepeats).distinct().sorted().forEach { limit ->
                OptionRow(
                    limitText(limit), settings.maxRepeats == limit, { sheet.close { close(); viewModel.change { it.copy(maxRepeats = limit) } } },
                    text = if (limit == 0) "Safest: nothing disappears unnoticed" else null,
                )
            }
        }
        FollowUpPicker.QuietStart -> TimeDialog(settings.quietStart, formats.is24Hour, { time -> viewModel.change { it.copy(quietStart = time) } }, close, title = "Quiet from")
        FollowUpPicker.QuietEnd -> TimeDialog(settings.quietEnd, formats.is24Hour, { time -> viewModel.change { it.copy(quietEnd = time) } }, close, title = "Quiet until")
        null -> Unit
    }
}

private fun limitText(limit: Int): String = if (limit == 0) "Never" else Formats.plural(limit, "reminder")

private sealed interface AlertPicker {
    data class Sound(val priority: Priority?) : AlertPicker
    data class Vibration(val priority: Priority?) : AlertPicker
}

/** How reminders sound and feel. `null` stands for habits. */
@Composable
fun AlertsPage(settings: Settings, viewModel: SettingsViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val health by rememberReminderHealth()
    var picker by remember { mutableStateOf<AlertPicker?>(null) }

    @Composable
    fun Choices(priority: Priority?) {
        val sound = if (priority == null) settings.habitSound else settings.soundFor(priority)
        val vibration = if (priority == null) settings.habitVibration else settings.vibrationFor(priority)
        NavigationRow("Sound", { picker = AlertPicker.Sound(priority) }, value = SoundCatalog.label(context, sound))
        Hairline(inset = 18.dp)
        NavigationRow("Vibration", { picker = AlertPicker.Vibration(priority) }, value = ReminderText.label(vibration))
    }

    DetailScaffold(onBack, title = "Sound and alerts", spacing = 16.dp) {
        item {
            Group("Urgent", note = "Urgent reminders use the alarm volume, so they are heard even when notifications are turned down.") {
                Choices(Priority.URGENT)
                Hairline(inset = 18.dp)
                SwitchRow("Full screen when locked", settings.fullScreenUrgent, { isOn -> viewModel.change { it.copy(fullScreenUrgent = isOn) } }, text = "Lights up the screen like an alarm clock")
                if (settings.fullScreenUrgent && health?.fullScreenAllowed == false) {
                    Hairline(inset = 18.dp)
                    NavigationRow("Android doesn\u2019t allow this yet", { SystemScreens.fullScreen(context) }, text = "Tap to give Nudge the permission")
                }
                Hairline(inset = 18.dp)
                SwitchRow("Keep ringing", settings.ringUntilAnswered, { isOn -> viewModel.change { it.copy(ringUntilAnswered = isOn) } }, text = "For up to 2 minutes each time, until you react")
            }
        }
        listOf(Priority.HIGH, Priority.MEDIUM, Priority.LOW).forEach { priority -> item { Group(priority.label()) { Choices(priority) } } }
        item { Group("Habits") { Choices(null) } }
        item { Group(note = "Android has the last word: a category that is switched off there stays silent.") { NavigationRow("Android\u2019s notification settings", { SystemScreens.notifications(context) }) } }
    }

    val close = { picker = null }
    when (val open = picker) {
        is AlertPicker.Sound -> {
            val priority = open.priority
            SoundSheet(name(priority), if (priority == null) settings.habitSound else settings.soundFor(priority), { sound ->
                if (sound != null) viewModel.change { if (priority == null) it.copy(habitSound = sound) else it.copy(sounds = it.sounds + (priority to sound)) }
            }, close)
        }
        is AlertPicker.Vibration -> {
            val priority = open.priority
            VibrationSheet(name(priority), if (priority == null) settings.habitVibration else settings.vibrationFor(priority), { style: VibrationStyle? ->
                if (style != null) viewModel.change { if (priority == null) it.copy(habitVibration = style) else it.copy(vibrations = it.vibrations + (priority to style)) }
            }, close)
        }
        null -> Unit
    }
}

private fun name(priority: Priority?) = if (priority == null) "Habit reminders" else "${priority.label()} priority"

/** A look ahead in the morning and a look back in the evening. */
@Composable
fun SummariesPage(settings: Settings, viewModel: SettingsViewModel, onBack: () -> Unit) {
    val formats = LocalFormats.current
    var isMorning by remember { mutableStateOf<Boolean?>(null) }
    DetailScaffold(onBack, title = "Daily summaries", spacing = 16.dp) {
        item { Summary("Morning briefing", "What today looks like, in one notification", settings.morningBriefing, settings.morningBriefingTime, formats, viewModel::setMorning) { isMorning = true } }
        item {
            Column {
                Summary("Evening check-in", "What is still open, and how tomorrow starts", settings.eveningReview, settings.eveningReviewTime, formats, viewModel::setEvening) { isMorning = false }
                Text(
                    "On days with nothing to say, Nudge stays quiet.", style = MaterialTheme.typography.bodySmall, color = NudgeTheme.colors.inkSecondary,
                    modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 12.dp),
                )
            }
        }
    }
    when (isMorning) {
        true -> TimeDialog(settings.morningBriefingTime, formats.is24Hour, { viewModel.setMorning(true, it) }, { isMorning = null }, title = "Morning briefing")
        false -> TimeDialog(settings.eveningReviewTime, formats.is24Hour, { viewModel.setEvening(true, it) }, { isMorning = null }, title = "Evening check-in")
        null -> Unit
    }
}

@Composable
private fun Summary(title: String, text: String, isOn: Boolean, time: LocalTime, formats: Formats, onChange: (Boolean, LocalTime) -> Unit, onPickTime: () -> Unit) {
    Group {
        SwitchRow(title, isOn, { onChange(it, time) }, text = text)
        if (isOn) {
            Hairline(inset = 18.dp)
            NavigationRow("Time", onPickTime, value = formats.time(time))
        }
    }
}
