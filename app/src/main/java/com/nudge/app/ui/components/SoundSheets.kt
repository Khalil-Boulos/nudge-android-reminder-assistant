package com.nudge.app.ui.components

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import com.nudge.app.domain.format.ReminderText
import com.nudge.app.domain.model.SoundChoice
import com.nudge.app.domain.model.VibrationStyle
import com.nudge.app.reminders.BundledSound
import com.nudge.app.reminders.SoundCatalog
import com.nudge.app.reminders.VibrationPatterns
import com.nudge.app.ui.theme.NudgeTheme

/** Plays one sound at a time, exactly as the notification would. */
class SoundPreview(private val context: Context) {
    private var playing: Ringtone? = null

    fun play(choice: String) {
        stop()
        val uri = SoundCatalog.uri(context, choice) ?: return
        playing = runCatching {
            RingtoneManager.getRingtone(context, uri)?.apply {
                audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                play()
            }
        }.getOrNull()
    }

    fun stop() {
        playing?.stop()
        playing = null
    }
}

/** Chooses a sound; tapping one plays it. [default] adds a "use the default" option on top. */
@Composable
fun SoundSheet(title: String, selected: String?, onSelect: (String?) -> Unit, onDismiss: () -> Unit, default: String? = null) {
    val context = LocalContext.current
    val preview = remember { SoundPreview(context) }
    DisposableEffect(Unit) { onDispose { preview.stop() } }
    var current by remember { mutableStateOf(selected) }
    fun choose(choice: String?) {
        current = choice
        onSelect(choice)
        preview.play(choice ?: default ?: SoundChoice.SILENT)
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.let { IntentCompat.getParcelableExtra(it, RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java) }
        if (result.resultCode == Activity.RESULT_OK && uri != null) choose(uri.toString())
    }

    NudgeSheet(onDismiss, title = title, subtitle = "Tap to listen") { sheet ->
        if (default != null) OptionRow("Default", current == null, { choose(null) }, text = SoundCatalog.label(context, default), icon = Icons.Rounded.Tune)
        BundledSound.entries.forEach { sound -> OptionRow(sound.label, current == sound.choice, { choose(sound.choice) }) }
        Hairline(Modifier.padding(vertical = 6.dp))
        OptionRow("Phone default", current == SoundChoice.SYSTEM, { choose(SoundChoice.SYSTEM) }, icon = Icons.Rounded.PhoneAndroid)
        val own = current?.takeIf { it.startsWith("content://") }
        OptionRow(
            "From this phone", own != null, { picker.launch(pickerIntent(own)) }, text = own?.let { SoundCatalog.label(context, it) }, icon = Icons.Rounded.LibraryMusic,
        )
        OptionRow("Silent", current == SoundChoice.SILENT, { choose(SoundChoice.SILENT) }, icon = Icons.Rounded.NotificationsOff)
        SheetRow(Modifier.padding(top = 12.dp)) { NudgeButton("Done", { sheet.close(onDismiss) }, Modifier.weight(1f)) }
    }
}

private fun pickerIntent(current: String?) = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
    .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION or RingtoneManager.TYPE_ALARM or RingtoneManager.TYPE_RINGTONE)
    .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
    .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, false)
    .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, current?.let(Uri::parse))

@Composable
fun VibrationSheet(title: String, selected: VibrationStyle?, onSelect: (VibrationStyle?) -> Unit, onDismiss: () -> Unit, default: VibrationStyle? = null) {
    val context = LocalContext.current
    var current by remember { mutableStateOf(selected) }
    fun choose(style: VibrationStyle?) {
        current = style
        onSelect(style)
        vibrate(context, style ?: default ?: VibrationStyle.OFF)
    }
    NudgeSheet(onDismiss, title = title, subtitle = "Tap to feel it") { sheet ->
        if (default != null) OptionRow("Default", current == null, { choose(null) }, text = ReminderText.label(default), icon = Icons.Rounded.Tune)
        VibrationStyle.entries.forEach { style -> OptionRow(ReminderText.label(style), current == style, { choose(style) }) }
        Text(
            "Your phone\u2019s silent and Do Not Disturb modes still apply.", style = MaterialTheme.typography.bodySmall, color = NudgeTheme.colors.inkSecondary,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
        )
        SheetRow(Modifier.padding(top = 8.dp)) { NudgeButton("Done", { sheet.close(onDismiss) }, Modifier.weight(1f)) }
    }
}

fun vibrate(context: Context, style: VibrationStyle) {
    val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        context.getSystemService(VibratorManager::class.java).defaultVibrator
    } else {
        context.getSystemService(Vibrator::class.java)
    }
    vibrator.cancel()
    VibrationPatterns.of(style)?.let { vibrator.vibrate(VibrationEffect.createWaveform(it, -1)) }
}
