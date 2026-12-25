package com.nudge.app.ui.settings

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NoPhotography
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nudge.app.data.backup.BackupFile
import com.nudge.app.data.backup.BackupFiles.Export
import com.nudge.app.data.backup.RestoreMode
import com.nudge.app.domain.format.Formats
import com.nudge.app.domain.model.Slot
import com.nudge.app.domain.settings.AutoBackup
import com.nudge.app.domain.settings.Settings
import com.nudge.app.platform.ScreenLock
import com.nudge.app.ui.common.LocalContainer
import com.nudge.app.ui.common.LocalFormats
import com.nudge.app.ui.components.ConfirmDialog
import com.nudge.app.ui.components.DetailScaffold
import com.nudge.app.ui.components.Hairline
import com.nudge.app.ui.components.NavigationRow
import com.nudge.app.ui.components.NudgeSheet
import com.nudge.app.ui.components.OptionRow
import com.nudge.app.ui.components.SegmentedChoice
import com.nudge.app.ui.components.SettingRow
import com.nudge.app.ui.components.SwitchRow
import com.nudge.app.ui.theme.NudgeTheme
import java.time.Instant

@Composable
fun BackupPage(settings: Settings, viewModel: SettingsViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val messages = LocalContainer.current.messages
    val found by viewModel.found.collectAsStateWithLifecycle()
    // Which file is being saved has to survive the file picker, which may push the app out of memory.
    var exporting by rememberSaveable { mutableStateOf(Export.BACKUP) }
    var requested by rememberSaveable { mutableStateOf(AutoBackup.DAILY) }

    val save = rememberLauncherForActivityResult(SaveFile()) { uri -> if (uri != null) viewModel.export(exporting, uri) }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) viewModel.open(uri) }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            viewModel.setAutoBackup(requested, uri)
        }
    }
    fun <T> ManagedActivityResultLauncher<T, *>.start(input: T) = try {
        launch(input)
    } catch (_: ActivityNotFoundException) {
        messages.show("This phone has no app for choosing files")
    }
    fun export(what: Export) {
        exporting = what
        save.start(what.mimeType to viewModel.suggestedName(what))
    }

    DetailScaffold(onBack, title = "Backup and export", spacing = 16.dp) {
        item {
            Group("Backup", note = "A backup holds everything: tasks, habits, history and settings. Keep it somewhere safe, because the file is not encrypted.") {
                NavigationRow("Back up now", { export(Export.BACKUP) }, text = lastBackup(settings.lastBackupAt), icon = Icons.Rounded.Save)
                Hairline(inset = 56.dp)
                NavigationRow("Restore a backup", { open.start(arrayOf("application/json", "text/plain", "application/octet-stream")) }, text = "From a file Nudge saved before", icon = Icons.Rounded.FileOpen)
            }
        }
        item {
            Group("Automatic backup", note = if (settings.autoBackup == AutoBackup.OFF) null else "Nudge keeps the seven most recent files.") {
                SegmentedChoice(
                    listOf(AutoBackup.OFF to "Off", AutoBackup.DAILY to "Every day", AutoBackup.WEEKLY to "Every week"), settings.autoBackup,
                    { choice ->
                        requested = choice
                        if (choice != AutoBackup.OFF && settings.autoBackupFolder == null) pickFolder.start(null) else viewModel.setAutoBackup(choice, null)
                    },
                    Modifier.padding(14.dp),
                )
                if (settings.autoBackup != AutoBackup.OFF) {
                    Hairline(inset = 56.dp)
                    NavigationRow("Folder", { requested = settings.autoBackup; pickFolder.start(settings.autoBackupFolder?.toUri()) }, text = folderName(settings.autoBackupFolder), icon = Icons.Rounded.FolderOpen)
                    if (settings.lastBackupFailed) {
                        Hairline(inset = 18.dp)
                        SettingRow("The last backup failed", text = "Please pick the folder again.", titleColor = NudgeTheme.colors.signalText)
                    }
                }
            }
        }
        item {
            Group("Export", note = "Tables you can open in any spreadsheet app.") {
                NavigationRow("Tasks", { export(Export.TASKS) }, text = "With dates, categories and history", icon = Icons.Rounded.TableChart)
                Hairline(inset = 56.dp)
                NavigationRow("Habits", { export(Export.HABITS) }, text = "Every check-in, day by day", icon = Icons.Rounded.LocalFireDepartment)
            }
        }
    }
    found?.let { file -> RestoreSheet(file, { mode -> viewModel.restore(file, mode) }, viewModel::closeFound) }
}

@Composable
private fun lastBackup(at: Instant?): String {
    val clock = LocalContainer.current.clock
    if (at == null) return "Not backed up yet"
    val time = at.atZone(clock.zone())
    return "Last time " + LocalFormats.current.slotInSentence(Slot(time.toLocalDate(), time.toLocalTime()), clock.today())
}

/** "Documents/Nudge" from a folder address such as `…/tree/primary%3ADocuments%2FNudge`. */
private fun folderName(uri: String?): String {
    val id = uri?.let { runCatching { DocumentsContract.getTreeDocumentId(it.toUri()) }.getOrNull() } ?: return "Choose a folder"
    return id.substringAfter(':').ifEmpty { "Internal storage" }
}

@Composable
private fun RestoreSheet(file: BackupFile, onRestore: (RestoreMode) -> Unit, onDismiss: () -> Unit) {
    val clock = LocalContainer.current.clock
    val formats = LocalFormats.current
    var isReplacing by remember { mutableStateOf(false) }
    val day = formats.dayInSentence(file.createdAt.atZone(clock.zone()).toLocalDate(), clock.today())
    NudgeSheet(onDismiss, title = "Restore this backup?", subtitle = "From $day, with ${Formats.plural(file.tasks.size, "task")} and ${Formats.plural(file.habits.size, "habit")}") { sheet ->
        OptionRow("Add to what is here", false, { sheet.close { onDismiss(); onRestore(RestoreMode.MERGE) } }, text = "Keeps your current tasks, habits and settings")
        OptionRow("Replace everything", false, { isReplacing = true }, text = "Goes back to exactly what is in the backup")
        if (isReplacing) {
            ConfirmDialog(
                "Replace everything?", "All tasks, habits and settings that are in Nudge now will be deleted first. This cannot be undone.", "Replace",
                onConfirm = { sheet.close { onDismiss(); onRestore(RestoreMode.REPLACE) } }, onDismiss = { isReplacing = false },
            )
        }
    }
}

/** Like the built-in contract, but with the file type chosen when it is launched. */
private class SaveFile : ActivityResultContract<Pair<String, String>, Uri?>() {
    override fun createIntent(context: Context, input: Pair<String, String>): Intent =
        Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(input.first).putExtra(Intent.EXTRA_TITLE, input.second)

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? = intent?.data?.takeIf { resultCode == Activity.RESULT_OK }
}

@Composable
fun PrivacyPage(settings: Settings, viewModel: SettingsViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val messages = LocalContainer.current.messages
    var isDeleting by remember { mutableStateOf(false) }
    DetailScaffold(onBack, title = "Privacy", spacing = 16.dp) {
        item {
            Column(Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
                Text(
                    "Nudge has no permission to use the internet. What you write stays on this phone, unless you save a backup somewhere else yourself.",
                    style = MaterialTheme.typography.bodyMedium, color = NudgeTheme.colors.inkSecondary,
                )
            }
        }
        item {
            Group("Hide from others", note = "With the app lock on, you can still add reminders without unlocking.") {
                SwitchRow("On the lock screen", settings.hideOnLockScreen, { isOn -> viewModel.change { it.copy(hideOnLockScreen = isOn) } }, text = "Shows that there is a reminder, but not what it says", icon = Icons.Rounded.VisibilityOff)
                Hairline(inset = 56.dp)
                SwitchRow(
                    "App lock", settings.appLock,
                    { isOn -> if (isOn && !ScreenLock.isSetUp(context)) messages.show("Set up a screen lock on your phone first") else viewModel.change { it.copy(appLock = isOn) } },
                    text = "Asks for your fingerprint, face or PIN to open Nudge", icon = Icons.Rounded.Lock,
                )
                Hairline(inset = 56.dp)
                SwitchRow("Block screenshots", settings.blockScreenshots, { isOn -> viewModel.change { it.copy(blockScreenshots = isOn) } }, text = "Also hides Nudge in the list of recent apps", icon = Icons.Rounded.NoPhotography)
            }
        }
        item {
            Group("Start over") {
                SettingRow("Delete all data", text = "Tasks, habits, history and settings", icon = Icons.Rounded.DeleteForever, titleColor = NudgeTheme.colors.signalText, onClick = { isDeleting = true })
            }
        }
    }
    if (isDeleting) {
        ConfirmDialog(
            "Delete everything?", "All tasks, habits, history and settings will be gone. Without a backup there is no way to get them back.", "Delete everything",
            onConfirm = viewModel::deleteEverything, onDismiss = { isDeleting = false },
        )
    }
}
