package com.nudge.app.domain.capture

import com.nudge.app.domain.model.Category
import com.nudge.app.domain.model.Priority
import com.nudge.app.domain.model.Recurrence
import com.nudge.app.domain.model.Schedule
import java.time.LocalDate
import java.time.LocalTime

/** What Nudge understood from a sentence like "Call Sam every Sunday at 5pm !!". */
data class Capture(
    val title: String,
    val date: LocalDate? = null,
    val times: List<LocalTime> = emptyList(),
    val recurrence: Recurrence? = null,
    val priority: Priority? = null,
    val category: Category? = null,
    /** True when the category was inferred from the wording rather than typed as a #tag. */
    val isCategoryGuessed: Boolean = false,
    val leadMinutes: List<Int> = emptyList(),
    /** Extra detail worth keeping that has no field of its own, e.g. the end of "3 to 5pm". */
    val description: String = "",
    /** The parts of the input that were understood, for highlighting. */
    val tokens: List<CaptureToken> = emptyList(),
) {
    val schedule: Schedule? get() = date?.let { Schedule(it, times, recurrence) }
}

/** Characters [start] until [end] of the original input. */
data class CaptureToken(val start: Int, val end: Int, val kind: TokenKind)

enum class TokenKind { DATE, TIME, REPEAT, PRIORITY, CATEGORY, LEAD }
