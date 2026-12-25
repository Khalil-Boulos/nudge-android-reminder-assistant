package com.nudge.app.data.backup

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.nudge.app.domain.AppClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException
import java.io.IOException
import java.time.LocalDate

/** Moves backups and exports between the app and wherever the user keeps their files. */
class BackupFiles(private val context: Context, private val backups: BackupRepository, private val clock: AppClock) {

    enum class Export(val suffix: String, val mimeType: String) {
        BACKUP("backup.json", "application/json"),
        TASKS("tasks.csv", "text/csv"),
        HABITS("habits.csv", "text/csv"),
    }

    fun suggestedName(export: Export): String = "nudge-${clock.today()}-${export.suffix}"

    suspend fun export(export: Export, to: Uri) {
        val file = backups.export()
        write(
            to,
            when (export) {
                Export.BACKUP -> BackupCodec.encode(file)
                Export.TASKS -> CsvExport.tasks(file, clock.zone())
                Export.HABITS -> CsvExport.habits(file)
            },
        )
    }

    /** @throws BackupException with a message for the user if the file is not usable. */
    suspend fun read(from: Uri): BackupFile = withContext(Dispatchers.IO) {
        val text = try {
            context.contentResolver.openInputStream(from)?.use { it.readBytes().decodeToString() }
        } catch (e: IOException) {
            throw BackupException("This file could not be opened.", e)
        } catch (e: SecurityException) {
            throw BackupException("Nudge is not allowed to read this file.", e)
        } ?: throw BackupException("This file could not be opened.")
        BackupCodec.decode(text)
    }

    /** Adds today's backup to [folder] and keeps the most recent [KEEP]. */
    suspend fun writeAutomatic(folder: Uri) = withContext(Dispatchers.IO) {
        val directory = DocumentFile.fromTreeUri(context, folder)?.takeIf { it.canWrite() }
            ?: throw FileNotFoundException("The backup folder is gone or no longer writable")
        val name = automaticName(clock.today())
        val existing = directory.listFiles().filter { AUTOMATIC.matches(it.name.orEmpty()) }
        val target = existing.firstOrNull { it.name == name }
            ?: directory.createFile(Export.BACKUP.mimeType, name)
            ?: throw IOException("The backup file could not be created")
        write(target.uri, BackupCodec.encode(backups.export()))
        (existing.filter { it.name != name } + target).sortedByDescending { it.name }.drop(KEEP).forEach { it.delete() }
    }

    private suspend fun write(to: Uri, text: String) = withContext(Dispatchers.IO) {
        // "wt" truncates: overwriting a longer file must not leave its tail behind.
        val stream = context.contentResolver.openOutputStream(to, "wt") ?: throw IOException("The file could not be opened for writing")
        stream.use { it.write(text.encodeToByteArray()) }
    }

    companion object {
        private const val KEEP = 7
        private val AUTOMATIC = Regex("""nudge-auto-\d{4}-\d{2}-\d{2}\.json""")
        fun automaticName(date: LocalDate) = "nudge-auto-$date.json"
    }
}
