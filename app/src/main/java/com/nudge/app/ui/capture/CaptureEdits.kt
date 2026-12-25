package com.nudge.app.ui.capture

import com.nudge.app.domain.model.Priority
import com.nudge.app.domain.model.Recurrence
import com.nudge.app.domain.task.TaskDraft
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** A value the user chose, which may be "none". */
data class Picked<T>(val value: T)

/** What the user set by tapping while capturing. It wins over whatever the text says. */
data class CaptureEdits(
    val date: Picked<LocalDate?>? = null,
    val times: List<LocalTime>? = null,
    val recurrence: Picked<Recurrence?>? = null,
    val priority: Priority? = null,
    val categoryId: Long? = null,
    /** The day to assume when neither the user nor the text names one, e.g. the day open in the calendar. */
    val assumedDate: LocalDate? = null,
    /** Longer text that came along when something was shared with Nudge. */
    val description: String = "",
) {
    fun applyTo(parsed: TaskDraft, now: LocalDateTime): TaskDraft {
        val draft = if (description.isEmpty()) parsed else parsed.copy(description = description)
        if (date != null && date.value == null) {
            return draft.copy(date = null, times = emptyList(), recurrence = null, leadMinutes = emptyList()).withLabels()
        }
        var result = draft.copy(date = date?.value ?: draft.date ?: assumedDate)
        if (times != null) result = result.withTimes(times, now)
        if (recurrence != null) {
            // A rule needs a first day; without one it starts today.
            result = result.copy(recurrence = recurrence.value, date = result.date ?: now.toLocalDate().takeIf { recurrence.value != null })
        }
        return result.withLabels()
    }

    private fun TaskDraft.withLabels() = copy(
        priority = this@CaptureEdits.priority ?: priority, categoryId = this@CaptureEdits.categoryId ?: categoryId,
    )
}
