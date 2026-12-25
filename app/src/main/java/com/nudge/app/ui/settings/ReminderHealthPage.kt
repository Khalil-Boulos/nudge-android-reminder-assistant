package com.nudge.app.ui.settings

import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nudge.app.di.AppContainer
import com.nudge.app.platform.ReminderHealth
import com.nudge.app.platform.SystemScreens
import com.nudge.app.ui.common.rememberNotificationRequest
import com.nudge.app.ui.common.rememberReminderHealth
import com.nudge.app.ui.components.ButtonKind
import com.nudge.app.ui.components.DetailScaffold
import com.nudge.app.ui.components.Hairline
import com.nudge.app.ui.components.NudgeButton
import com.nudge.app.ui.components.NudgeCard
import com.nudge.app.ui.components.TextAction
import com.nudge.app.ui.theme.NudgeTheme
import com.nudge.app.ui.theme.medium
import kotlinx.coroutines.delay

/** Everything that can keep a reminder from arriving, what to do about it, and a way to try it out. */
@Composable
fun ReminderHealthPage(sendTest: () -> Unit, onBack: () -> Unit) {
    val health by rememberReminderHealth()
    DetailScaffold(onBack, title = "Reliable reminders", spacing = 16.dp) {
        health?.let { current ->
            item { Checks(current) }
            item { TestCard(current, sendTest) }
            manufacturerTip()?.let { tip -> item { TipCard(tip) } }
        }
    }
}

@Composable
private fun Checks(health: ReminderHealth) {
    val context = LocalContext.current
    val askForNotifications = rememberNotificationRequest()
    NudgeCard(Modifier.fillMaxWidth()) {
        Check(health.notificationsAllowed, isEssential = true, "Notifications", if (health.notificationsAllowed) "Allowed" else "Without them, Nudge can\u2019t remind you of anything", "Allow", askForNotifications)
        if (health.notificationsAllowed && health.blockedChannels.isNotEmpty()) {
            Hairline(inset = 54.dp)
            Check(false, isEssential = true, "Switched off in Android", health.blockedChannels.joinToString(), "Change") { SystemScreens.notifications(context) }
        }
        Hairline(inset = 54.dp)
        Check(health.exactAlarmsAllowed, isEssential = true, "On time", if (health.exactAlarmsAllowed) "Reminders arrive to the minute" else "Without exact alarms, Android may delay reminders", "Allow") { SystemScreens.exactAlarms(context) }
        Hairline(inset = 54.dp)
        Check(health.unrestrictedBattery, isEssential = false, "Battery saving", if (health.unrestrictedBattery) "Nudge may work in the background" else "Recommended, so your phone never puts Nudge to sleep", "Allow") { SystemScreens.battery(context) }
        Hairline(inset = 54.dp)
        Check(health.fullScreenAllowed, isEssential = false, "Full screen", if (health.fullScreenAllowed) "Urgent reminders light up a locked phone" else "Recommended, so urgent reminders can light up a locked phone", "Allow") { SystemScreens.fullScreen(context) }
    }
}

@Composable
private fun Check(isFine: Boolean, isEssential: Boolean, title: String, text: String, action: String, onFix: () -> Unit) {
    val colors = NudgeTheme.colors
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        val (icon, tint, state) = when {
            isFine -> Triple(Icons.Rounded.CheckCircle, colors.done, "Fine")
            isEssential -> Triple(Icons.Rounded.Error, colors.signal, "Problem")
            else -> Triple(Icons.Rounded.RadioButtonUnchecked, colors.inkSecondary, "Recommended")
        }
        Icon(icon, contentDescription = state, tint = tint, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge.medium(), color = colors.ink)
            Text(text, style = MaterialTheme.typography.bodySmall, color = colors.inkSecondary)
        }
        if (!isFine) TextAction(action, onFix, color = if (isEssential) colors.signalText else colors.ink)
    }
}

/** The proof: a reminder that travels the same way as a real one. */
@Composable
private fun TestCard(health: ReminderHealth, sendTest: () -> Unit) {
    val colors = NudgeTheme.colors
    var secondsLeft by remember { mutableIntStateOf(0) }
    LaunchedEffect(secondsLeft > 0) {
        while (secondsLeft > 0) {
            delay(1_000)
            secondsLeft--
        }
    }
    NudgeCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            Text("Try it", style = MaterialTheme.typography.titleMedium, color = colors.ink)
            Text(
                if (secondsLeft > 0) "Lock your phone now. The test reminder arrives in $secondsLeft s." else "Nudge sends you a reminder in ${AppContainer.TEST_DELAY_SECONDS} seconds, the same way as a real one. Lock your phone and see for yourself.",
                style = MaterialTheme.typography.bodyMedium, color = colors.inkSecondary, modifier = Modifier.padding(top = 4.dp, bottom = 14.dp),
            )
            NudgeButton(
                "Send a test reminder", { sendTest(); secondsLeft = AppContainer.TEST_DELAY_SECONDS.toInt() }, Modifier.fillMaxWidth(),
                kind = ButtonKind.SECONDARY, icon = Icons.Rounded.NotificationsActive, enabled = health.notificationsAllowed && secondsLeft == 0,
            )
        }
    }
}

private class Tip(val maker: String, val text: String)

@Composable
private fun TipCard(tip: Tip) {
    val context = LocalContext.current
    val colors = NudgeTheme.colors
    NudgeCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 8.dp)) {
            Text("On a ${tip.maker} phone", style = MaterialTheme.typography.titleMedium, color = colors.ink)
            Text(tip.text, style = MaterialTheme.typography.bodyMedium, color = colors.inkSecondary, modifier = Modifier.padding(top = 4.dp))
        }
        TextAction("Open Nudge\u2019s app info", { SystemScreens.appInfo(context) }, Modifier.padding(start = 6.dp, bottom = 8.dp), color = colors.signalText)
    }
}

/** Some makers stop background apps in ways Android itself does not. No app can switch that off, only the user can. */
private fun manufacturerTip(maker: String = Build.MANUFACTURER): Tip? = when (maker.lowercase()) {
    "samsung" -> Tip("Samsung", "Go to Settings, Battery, Background usage limits, and add Nudge to \u201CNever sleeping apps\u201D.")
    "xiaomi", "redmi", "poco" -> Tip("Xiaomi", "In the app info, switch on \u201CAutostart\u201D and set the battery saver to \u201CNo restrictions\u201D.")
    "huawei" -> Tip("Huawei", "Go to Settings, Battery, App launch, set Nudge to \u201CManage manually\u201D and leave everything on.")
    "honor" -> Tip("Honor", "Go to Settings, Battery, App launch, set Nudge to \u201CManage manually\u201D and leave everything on.")
    "oneplus" -> Tip("OnePlus", "In the app info, open \u201CBattery usage\u201D and allow background activity and auto launch.")
    "oppo", "realme" -> Tip(if (maker.lowercase() == "oppo") "OPPO" else "realme", "In the app info, open \u201CBattery usage\u201D and allow background activity and auto launch.")
    "vivo", "iqoo" -> Tip("vivo", "Go to Settings, Battery, and allow high background power consumption for Nudge. Also allow \u201CAutostart\u201D.")
    else -> null
}
