package com.nudge.app.ui.alert

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nudge.app.domain.format.Formats
import com.nudge.app.domain.model.TaskWithSubtasks
import com.nudge.app.ui.common.LocalFormats
import com.nudge.app.ui.components.ButtonKind
import com.nudge.app.ui.components.ChoiceChip
import com.nudge.app.ui.components.NudgeButton
import com.nudge.app.ui.theme.NudgeTheme
import com.nudge.app.ui.theme.centered
import com.nudge.app.ui.theme.tabular
import java.time.LocalDate

/** Made to be understood and answered half asleep: one thing to read, two big buttons. */
@Composable
fun AlertScreen(item: TaskWithSubtasks, state: AlertState, onDone: () -> Unit, onSnooze: (Int) -> Unit, onSilence: () -> Unit, onUnlock: () -> Unit) {
    val colors = NudgeTheme.colors
    val formats = LocalFormats.current
    val today = state.now.toLocalDate()
    Box(Modifier.fillMaxSize().background(colors.background).windowInsetsPadding(WindowInsets.safeDrawing), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 480.dp).fillMaxSize().padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Pulse()
                Text(formats.time(state.now.toLocalTime()), style = MaterialTheme.typography.titleMedium.tabular(), color = colors.inkSecondary, modifier = Modifier.padding(top = 28.dp))
                Text(
                    if (state.hidesDetails) "An urgent reminder" else item.task.title,
                    style = MaterialTheme.typography.displaySmall.centered(), color = colors.ink, maxLines = 5, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 10.dp).semantics { heading(); liveRegion = LiveRegionMode.Assertive },
                )
                if (!state.hidesDetails) Details(item, formats, today)
            }
            Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (state.hidesDetails) NudgeButton("Unlock to see it", onUnlock, Modifier.fillMaxWidth(), kind = ButtonKind.SECONDARY, icon = Icons.Rounded.LockOpen)
                NudgeButton("Done", onDone, Modifier.fillMaxWidth().height(64.dp), icon = Icons.Rounded.Check)
                NudgeButton("Snooze for ${formats.duration(state.snoozeMinutes)}", { onSnooze(state.snoozeMinutes) }, Modifier.fillMaxWidth().height(64.dp), kind = ButtonKind.SECONDARY, icon = Icons.Rounded.Snooze)
                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (SNOOZES - state.snoozeMinutes).take(4).forEach { minutes -> ChoiceChip(formats.duration(minutes), false, { onSnooze(minutes) }) }
                }
                NudgeButton("Not now, ask me again later", onSilence, kind = ButtonKind.QUIET)
                if (state.waiting > 1) Text("${Formats.plural(state.waiting - 1, "more urgent reminder")} after this", style = MaterialTheme.typography.bodySmall, color = colors.inkSecondary)
            }
        }
    }
}

private val SNOOZES = listOf(5, 10, 15, 30, 60)

@Composable
private fun Details(item: TaskWithSubtasks, formats: Formats, today: LocalDate) {
    val colors = NudgeTheme.colors
    item.task.due?.let { due ->
        Text("Due " + formats.slotInSentence(due, today), style = MaterialTheme.typography.bodyLarge.centered(), color = colors.signalText, modifier = Modifier.padding(top = 10.dp))
    }
    if (item.task.description.isNotBlank()) {
        Text(item.task.description, style = MaterialTheme.typography.bodyLarge.centered(), color = colors.inkSecondary, maxLines = 6, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 18.dp))
    }
    val open = item.subtasks.filter { !it.isDone }
    if (open.isNotEmpty()) {
        Column(Modifier.padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            open.take(4).forEach { Text("\u2022  ${it.title}", style = MaterialTheme.typography.bodyLarge, color = colors.inkSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            if (open.size > 4) Text("and ${open.size - 4} more", style = MaterialTheme.typography.bodyMedium, color = colors.inkSecondary)
        }
    }
    Spacer(Modifier.height(16.dp))
}

/** The nudge dot, calling. */
@Composable
private fun Pulse() {
    val signal = NudgeTheme.colors.signal
    val transition = rememberInfiniteTransition(label = "pulse")
    val wave by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(1_800), RepeatMode.Restart), label = "wave")
    Canvas(Modifier.padding(top = 24.dp).size(120.dp)) {
        val dot = 17.dp.toPx()
        val reach = size.minDimension / 2
        listOf(wave, (wave + 0.5f) % 1f).forEach { t -> drawCircle(signal, dot + (reach - dot) * t, alpha = 0.28f * (1f - t)) }
        drawCircle(signal, dot)
    }
}
