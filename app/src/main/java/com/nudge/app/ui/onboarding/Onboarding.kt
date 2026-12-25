package com.nudge.app.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nudge.app.platform.ReminderHealth
import com.nudge.app.platform.SystemScreens
import com.nudge.app.ui.common.rememberNotificationRequest
import com.nudge.app.ui.common.rememberReminderHealth
import com.nudge.app.ui.components.BoxedField
import com.nudge.app.ui.components.Hairline
import com.nudge.app.ui.components.NudgeButton
import com.nudge.app.ui.components.NudgeCard
import com.nudge.app.ui.components.Scene
import com.nudge.app.ui.components.SceneArt
import com.nudge.app.ui.components.TextAction
import com.nudge.app.ui.theme.NudgeTheme
import com.nudge.app.ui.theme.centered
import com.nudge.app.ui.theme.medium

/** Two steps: say hello, and make sure reminders can get through. Everything else explains itself in the app. */
@Composable
fun Onboarding(onDone: (name: String, restoresBackup: Boolean) -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    var name by rememberSaveable { mutableStateOf("") }
    var restores by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = step > 0) { step-- }
    Box(Modifier.fillMaxSize().background(NudgeTheme.colors.background).windowInsetsPadding(WindowInsets.safeDrawing), contentAlignment = Alignment.TopCenter) {
        AnimatedContent(
            step, Modifier.widthIn(max = 480.dp).fillMaxSize(), label = "step",
            transitionSpec = {
                val direction = if (targetState > initialState) 1 else -1
                (slideInHorizontally { it / 4 * direction } + fadeIn()) togetherWith (slideOutHorizontally { -it / 4 * direction } + fadeOut())
            },
        ) { shown ->
            if (shown == 0) {
                Welcome(name, { name = it }, { restores = false; step = 1 }, { restores = true; step = 1 })
            } else {
                Access { onDone(name.trim(), restores) }
            }
        }
    }
}

/** Scrolling content with the button in reach at the bottom, also on small screens and with the keyboard open. */
@Composable
private fun Step(bottom: @Composable () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 28.dp)) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) { content() }
        Column(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) { bottom() }
    }
}

@Composable
private fun Title(title: String, text: String) {
    Text(
        title, style = MaterialTheme.typography.displaySmall.centered(), color = NudgeTheme.colors.ink,
        modifier = Modifier.semantics { heading() },
    )
    Text(text, style = MaterialTheme.typography.bodyLarge.centered(), color = NudgeTheme.colors.inkSecondary, modifier = Modifier.padding(top = 12.dp, bottom = 28.dp))
}

@Composable
private fun Welcome(name: String, onName: (String) -> Unit, onNext: () -> Unit, onRestore: () -> Unit) {
    Step(
        bottom = {
            NudgeButton("Get started", onNext, Modifier.fillMaxWidth())
            TextAction("I have a backup", onRestore, Modifier.padding(top = 4.dp), color = NudgeTheme.colors.inkSecondary)
        },
    ) {
        SceneArt(Scene.NUDGE, Modifier.padding(vertical = 44.dp).graphicsLayer { scaleX = 1.5f; scaleY = 1.5f })
        Title("Forget about forgetting", "Tell Nudge what matters. It reminds you at the right moment and keeps at it until it\u2019s done.")
        BoxedField(name, onName, "What should I call you? (optional)", onImeAction = onNext, maxLength = 40)
    }
}

@Composable
private fun Access(onDone: () -> Unit) {
    val context = LocalContext.current
    val health by rememberReminderHealth()
    val current = health ?: return
    val ask = rememberNotificationRequest()
    val isReady = current.notificationsAllowed && current.exactAlarmsAllowed
    Step(
        bottom = {
            if (isReady) {
                NudgeButton("Continue", onDone, Modifier.fillMaxWidth())
            } else {
                NudgeButton(
                    if (current.notificationsAllowed) "Allow exact alarms" else "Allow notifications",
                    { if (current.notificationsAllowed) SystemScreens.exactAlarms(context) else ask() }, Modifier.fillMaxWidth(),
                )
                TextAction("Not now", onDone, Modifier.padding(top = 4.dp), color = NudgeTheme.colors.inkSecondary)
            }
        },
    ) {
        Title("Let me reach you", "A reminder only helps if it gets through, even when your phone is locked.")
        AccessList(current, ask)
    }
}

@Composable
private fun AccessList(health: ReminderHealth, askForNotifications: () -> Unit) {
    val context = LocalContext.current
    NudgeCard(Modifier.fillMaxWidth()) {
        Access(Icons.Rounded.NotificationsActive, "Notifications", "So Nudge can remind you at all", health.notificationsAllowed, askForNotifications)
        Hairline(inset = 56.dp)
        Access(Icons.Rounded.Schedule, "Exact alarms", "So reminders arrive to the minute", health.exactAlarmsAllowed) { SystemScreens.exactAlarms(context) }
        Hairline(inset = 56.dp)
        Access(Icons.Rounded.BatteryChargingFull, "Background work", "So your phone never puts Nudge to sleep", health.unrestrictedBattery) { SystemScreens.battery(context) }
        if (!health.fullScreenAllowed) {
            Hairline(inset = 56.dp)
            Access(Icons.Rounded.Fullscreen, "Full screen", "So urgent reminders can wake the screen", false) { SystemScreens.fullScreen(context) }
        }
    }
}

@Composable
private fun Access(icon: ImageVector, title: String, text: String, isAllowed: Boolean, onAllow: () -> Unit) {
    val colors = NudgeTheme.colors
    Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = colors.inkSecondary, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge.medium(), color = colors.ink)
            Text(text, style = MaterialTheme.typography.bodySmall, color = colors.inkSecondary)
        }
        if (isAllowed) {
            Icon(Icons.Rounded.CheckCircle, contentDescription = "Allowed", tint = colors.done, modifier = Modifier.padding(horizontal = 12.dp).size(24.dp))
        } else {
            TextAction("Allow", onAllow, color = colors.signalText)
        }
    }
}
