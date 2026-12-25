package com.nudge.app.data.backup

import com.nudge.app.domain.format.Formats
import com.nudge.app.domain.model.Outcome
import com.nudge.app.domain.model.Recurrence
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Spreadsheet-friendly exports. Dates stay ISO formatted so every tool can sort them. */
object CsvExport {

    fun tasks(file: BackupFile, zone: ZoneId): String {
        fun local(moment: Instant) = moment.atZone(zone).format(MOMENT)
        val categories = file.categories.associate { it.id to it.name }
        val formats = Formats(is24Hour = true)
        val rows = file.tasks.map { task ->
            val rule = task.repeat?.let { Recurrence(it.unit, it.interval, it.days.toSet(), it.monthlyMode, it.until) }
            listOf(
                task.title,
                task.description,
                categories[task.categoryId].orEmpty(),
                task.priority.name.lowercase(),
                task.status.name.lowercase(),
                task.due?.date?.toString().orEmpty(),
                task.due?.time?.toString().orEmpty(),
                if (rule != null && task.startDate != null) formats.repeat(rule, task.startDate) else "",
                task.checklist.joinToString("; ") { (if (it.done) "[x] " else "[ ] ") + it.title },
                task.notes.joinToString("; ") { it.text },
                task.history.count { it.outcome == Outcome.COMPLETED }.toString(),
                local(task.createdAt),
                task.closedAt?.let(::local).orEmpty(),
            )
        }
        return csv(
            listOf(
                "Title", "Description", "Category", "Priority", "Status", "Due date", "Due time", "Repeats",
                "Checklist", "Notes", "Times completed", "Created", "Closed",
            ),
            rows,
        )
    }

    /** One row per habit and day. */
    fun habits(file: BackupFile): String = csv(
        listOf("Habit", "Date", "Count", "Goal", "Unit", "Done"),
        file.habits.flatMap { habit ->
            habit.entries.toSortedMap().map { (date, count) ->
                listOf(habit.name, date, count.toString(), habit.target.toString(), habit.unit, if (count >= habit.target) "yes" else "no")
            }
        },
    )

    private fun csv(header: List<String>, rows: List<List<String>>): String =
        (listOf(header) + rows).joinToString("\r\n", postfix = "\r\n") { row -> row.joinToString(",", transform = ::cell) }

    /** Quotes when needed, and defuses text that a spreadsheet would run as a formula. */
    internal fun cell(value: String): String {
        val safe = if (value.firstOrNull() in FORMULA_STARTS) "'$value" else value
        return if (safe.any { it in "\",\r\n" }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }

    /** The way spreadsheets recognize a point in time. */
    private val MOMENT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT)

    private val FORMULA_STARTS = setOf('=', '+', '-', '@', '\t')
}
