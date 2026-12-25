package com.nudge.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AddAlert
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nudge.app.BuildConfig
import com.nudge.app.domain.format.Formats
import com.nudge.app.domain.model.Priority
import com.nudge.app.domain.settings.Settings
import com.nudge.app.domain.settings.ThemeMode
import com.nudge.app.platform.ReminderHealth
import com.nudge.app.reminders.SoundCatalog
import com.nudge.app.ui.common.LocalContainer
import com.nudge.app.ui.common.LocalFormats
import com.nudge.app.ui.components.Hairline
import com.nudge.app.ui.components.NavigationRow
import com.nudge.app.ui.components.NudgeCard
import com.nudge.app.ui.components.SectionHeader
import com.nudge.app.ui.components.TabList
import com.nudge.app.ui.components.TabTitle
import com.nudge.app.ui.components.ToneIcon
import com.nudge.app.ui.tasks.label
import com.nudge.app.ui.theme.NudgeTheme
import com.nudge.app.ui.theme.Tone

@Composable
fun SettingsScreen(state: SettingsState?, health: ReminderHealth?, open: (Any) -> Unit, contentPadding: PaddingValues, list: LazyListState = rememberLazyListState()) {
    if (state == null) return
    val settings = state.settings
    TabList(contentPadding, state = list, spacing = 14.dp, bottomRoom = 24.dp) {
        item { TabTitle("Settings") }
        if (health != null) item { HealthCard(health) { open(ReminderHealthRoute) } }
        item {
            val formats = LocalFormats.current
            Group("Reminders") {
                Entry("New reminders", newReminders(settings, formats), Icons.Rounded.AddAlert) { open(NewRemindersRoute) }
                Hairline(inset = 56.dp)
                Entry("If you miss one", if (settings.repeatUntilDone) "Comes back until you deal with it" else "Reminds you only once", Icons.Rounded.Replay) { open(FollowUpsRoute) }
                Hairline(inset = 56.dp)
                Entry("Sound and alerts", soundSummary(settings), Icons.AutoMirrored.Rounded.VolumeUp) { open(AlertsRoute) }
                Hairline(inset = 56.dp)
                Entry("Daily summaries", summaries(settings, formats), Icons.Rounded.WbTwilight) { open(SummariesRoute) }
            }
        }
        item {
            Group("App") {
                Entry("Appearance", themeName(settings.theme), Icons.Rounded.Palette) { open(AppearanceRoute) }
                Hairline(inset = 56.dp)
                Entry("Categories", state.categories.joinToString { it.name }, Icons.Rounded.LocalOffer) { open(CategoriesRoute) }
                Hairline(inset = 56.dp)
                Entry("Quick capture", "Add reminders from anywhere", Icons.Rounded.Bolt) { open(QuickCaptureRoute) }
            }
        }
        item {
            val formats = LocalFormats.current
            val container = LocalContainer.current
            Group("Your data") {
                val backup = when {
                    settings.lastBackupFailed -> "The last automatic backup failed"
                    settings.lastBackupAt == null -> "No backup yet"
                    else -> "Last backup " + formats.dayInSentence(settings.lastBackupAt.atZone(container.clock.zone()).toLocalDate(), container.clock.today())
                }
                Entry("Backup and export", backup, Icons.Rounded.Save) { open(BackupRoute) }
                Hairline(inset = 56.dp)
                Entry("Privacy", "Everything stays on this phone", Icons.Rounded.CloudOff) { open(PrivacyRoute) }
            }
        }
        item { Group { Entry("About Nudge", "Version ${BuildConfig.VERSION_NAME}", Icons.Rounded.Info) { open(AboutRoute) } } }
    }
}

@Composable
private fun Entry(title: String, text: String, icon: ImageVector, onClick: () -> Unit) = NavigationRow(title, onClick, text = text, icon = icon)

/** Rows that belong together, with an optional heading above and explanation below. */
@Composable
fun Group(title: String? = null, note: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        if (title != null) SectionHeader(title)
        NudgeCard(Modifier.fillMaxWidth(), animatesSize = true, content = content)
        if (note != null) Note(note)
    }
}

@Composable
fun Note(text: String, modifier: Modifier = Modifier) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = NudgeTheme.colors.inkSecondary, modifier = modifier.padding(start = 6.dp, end = 6.dp, top = 8.dp))

/** The most important thing a reminder app can tell about itself: whether it can reach you. */
@Composable
private fun HealthCard(health: ReminderHealth, onOpen: () -> Unit) {
    val colors = NudgeTheme.colors
    val (title, text) = when {
        health.hasProblem -> "Reminders may not reach you" to "Tap to see what to change"
        !health.unrestrictedBattery || !health.fullScreenAllowed -> "Reminders are working" to "One more step makes them even more reliable"
        else -> "Reminders are working" to "Nothing is in their way"
    }
    val tone = if (health.hasProblem) Tone(colors.signalText, colors.signal, colors.signalSoft) else Tone(colors.doneText, colors.done, colors.doneSoft)
    NudgeCard(Modifier.fillMaxWidth(), onClick = onOpen, onClickLabel = "Open") {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            ToneIcon(if (health.hasProblem) Icons.Rounded.NotificationsOff else Icons.Rounded.NotificationsActive, tone, size = 44.dp)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = colors.ink)
                Text(text, style = MaterialTheme.typography.bodySmall, color = colors.inkSecondary)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = colors.inkFaint, modifier = Modifier.size(22.dp))
        }
    }
}

private fun newReminders(settings: Settings, formats: Formats) =
    "${settings.defaultPriority.label()} priority, snooze for ${formats.duration(settings.snoozeMinutes)}"

@Composable
private fun soundSummary(settings: Settings): String {
    val context = LocalContext.current
    return "${SoundCatalog.label(context, settings.soundFor(Priority.MEDIUM))}, and ${SoundCatalog.label(context, settings.soundFor(Priority.URGENT))} when it\u2019s urgent"
}

private fun summaries(settings: Settings, formats: Formats): String {
    val times = listOfNotNull(settings.morningBriefingTime.takeIf { settings.morningBriefing }, settings.eveningReviewTime.takeIf { settings.eveningReview })
    return if (times.isEmpty()) "Off" else times.joinToString(" and ", transform = formats::time)
}

fun themeName(mode: ThemeMode): String = when (mode) {
    ThemeMode.SYSTEM -> "Same as your phone"
    ThemeMode.LIGHT -> "Light"
    ThemeMode.DARK -> "Dark"
}
