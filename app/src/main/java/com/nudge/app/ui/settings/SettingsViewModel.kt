package com.nudge.app.ui.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nudge.app.data.backup.BackupException
import com.nudge.app.data.backup.BackupFile
import com.nudge.app.data.backup.BackupFiles
import com.nudge.app.data.backup.RestoreMode
import com.nudge.app.di.AppContainer
import com.nudge.app.domain.format.Formats
import com.nudge.app.domain.model.Category
import com.nudge.app.domain.settings.AutoBackup
import com.nudge.app.domain.settings.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.LocalTime

data class SettingsState(val settings: Settings, val categories: List<Category>)

/** Shared by the settings tab and all its pages. Every change takes effect at once; there is no "save". */
class SettingsViewModel(private val container: AppContainer) : ViewModel() {

    val state: StateFlow<SettingsState?> = combine(container.settings.settings, container.categories.categories, ::SettingsState)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _found = MutableStateFlow<BackupFile?>(null)
    /** A backup that has been opened and waits for the user to decide what to do with it. */
    val found: StateFlow<BackupFile?> = _found.asStateFlow()

    fun change(block: (Settings) -> Settings) = launch { container.settings.update(block) }

    // ---- Daily summaries ----------------------------------------------------------------------------------

    /** Switching a summary on after its time must not send today's right away; it starts tomorrow. */
    fun setMorning(isOn: Boolean, at: LocalTime) = change {
        it.copy(morningBriefing = isOn, morningBriefingTime = at, lastBriefingDate = if (hasPassed(at)) container.clock.today() else it.lastBriefingDate)
    }

    fun setEvening(isOn: Boolean, at: LocalTime) = change {
        it.copy(eveningReview = isOn, eveningReviewTime = at, lastReviewDate = if (hasPassed(at)) container.clock.today() else it.lastReviewDate)
    }

    private fun hasPassed(time: LocalTime) = container.clock.local().toLocalTime() >= time

    // ---- Categories ---------------------------------------------------------------------------------------

    fun saveCategory(category: Category, onResult: (Boolean) -> Unit) {
        viewModelScope.launch { onResult(container.categories.save(category.copy(name = category.name.trim()))) }
    }

    fun deleteCategory(category: Category) = launch {
        container.categories.delete(category.id)
        container.settings.update { if (it.defaultCategoryId == category.id) it.copy(defaultCategoryId = null) else it }
        container.messages.show("${category.name} deleted")
    }

    // ---- Backup -------------------------------------------------------------------------------------------

    fun suggestedName(export: BackupFiles.Export): String = container.backupFiles.suggestedName(export)

    fun export(export: BackupFiles.Export, to: Uri) = files("Could not save the file. Is there enough space?") {
        container.backupFiles.export(export, to)
        if (export == BackupFiles.Export.BACKUP) {
            container.settings.update { it.copy(lastBackupAt = container.clock.now(), lastBackupFailed = false) }
            container.messages.show("Backup saved")
        } else {
            container.messages.show("Export saved")
        }
    }

    fun open(from: Uri) = files("This file could not be opened.") { _found.value = container.backupFiles.read(from) }

    fun closeFound() {
        _found.value = null
    }

    fun restore(file: BackupFile, mode: RestoreMode) = files("The backup could not be restored. Nothing was changed.") {
        val result = container.backups.restore(file, mode)
        // Rows have new ids now, so notifications that are still showing would point at the wrong ones.
        if (mode == RestoreMode.REPLACE) container.notifier.cancelAll()
        container.engine.sync()
        container.messages.show("Restored ${Formats.plural(result.tasks, "task")} and ${Formats.plural(result.habits, "habit")}")
    }

    fun setAutoBackup(frequency: AutoBackup, folder: Uri?) = change {
        it.copy(autoBackup = frequency, autoBackupFolder = folder?.toString() ?: it.autoBackupFolder, lastBackupFailed = false)
    }

    // ---- Everything ---------------------------------------------------------------------------------------

    fun deleteEverything() = launch {
        container.backups.deleteEverything()
        container.settings.update { Settings(onboardingDone = true, theme = it.theme, useWallpaperColors = it.useWallpaperColors) }
        container.notifier.cancelAll()
        container.engine.sync()
        container.messages.show("Everything has been deleted")
    }

    fun sendTestReminder() = container.sendTestReminder()

    private fun files(problem: String, block: suspend () -> Unit) = launch {
        try {
            block()
        } catch (e: BackupException) {
            container.messages.show(e.message ?: problem)
        } catch (_: IOException) {
            container.messages.show(problem)
        } catch (_: SecurityException) {
            container.messages.show(problem)
        }
    }

    private fun launch(block: suspend () -> Unit) {
        container.scope.launch { block() }
    }
}
