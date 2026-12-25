@file:UseSerializers(LocalTimeSerializer::class, LocalDateSerializer::class)

package com.nudge.app.domain.task

import com.nudge.app.domain.capture.Capture
import com.nudge.app.domain.model.Category
import com.nudge.app.domain.model.Priority
import com.nudge.app.domain.model.Recurrence
import com.nudge.app.domain.model.Schedule
import com.nudge.app.domain.model.Subtask
import com.nudge.app.domain.model.Task
import com.nudge.app.domain.model.TaskDetails
import com.nudge.app.domain.model.VibrationStyle
import com.nudge.app.domain.settings.LocalDateSerializer
import com.nudge.app.domain.settings.LocalTimeSerializer
import com.nudge.app.domain.settings.Settings
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

@Serializable
data class DraftItem(val key: Int, val title: String, val isDone: Boolean = false)

/** A task while it is being written: everything the user can set, and nothing the app keeps track of itself. */
@Serializable
data class TaskDraft(
    val title: String = "",
    val description: String = "",
    val categoryId: Long? = null,
    val priority: Priority = Priority.MEDIUM,
    val date: LocalDate? = null,
    val times: List<LocalTime> = emptyList(),
    val recurrence: Recurrence? = null,
    val leadMinutes: List<Int> = emptyList(),
    val repeatMinutes: Int? = null,
    val sound: String? = null,
    val vibration: VibrationStyle? = null,
    val checklist: List<DraftItem> = emptyList(),
) {
    val schedule: Schedule? get() = date?.let { Schedule(it, times.distinct().sorted(), recurrence) }
    val isSavable: Boolean get() = title.isNotBlank()

    fun subtasks(): List<Subtask> = checklist.filter { it.title.isNotBlank() }.map { Subtask(title = it.title.trim(), isDone = it.isDone) }

    /** Writes the draft onto [task], leaving the schedule to the caller. */
    fun applyTo(task: Task, fallbackCategory: Long): Task = task.copy(
        title = title.trim(),
        description = description.trim(),
        categoryId = categoryId ?: fallbackCategory,
        priority = priority,
        leadMinutes = if (date == null) emptyList() else leadMinutes.distinct().sortedDescending(),
        repeatMinutes = repeatMinutes,
        sound = sound,
        vibration = vibration,
    )

    fun toNewTask(now: Instant, fallbackCategory: Long): Task =
        applyTo(Task(title = title, categoryId = fallbackCategory, createdAt = now), fallbackCategory)

    /** Picking a time without a day means the next time the clock shows it. */
    fun withTimes(times: List<LocalTime>, now: LocalDateTime): TaskDraft {
        val sorted = times.distinct().sorted()
        val day = date ?: if (sorted.isEmpty()) null else if (sorted.last() > now.toLocalTime()) now.toLocalDate() else now.toLocalDate().plusDays(1)
        return copy(times = sorted, date = day)
    }

    fun toJson(): String = Json.encodeToString(serializer(), this)

    companion object {
        fun fromJson(json: String): TaskDraft = Json.decodeFromString(serializer(), json)

        fun blank(settings: Settings, date: LocalDate? = null) = TaskDraft(
            date = date, categoryId = settings.defaultCategoryId, priority = settings.defaultPriority, leadMinutes = settings.defaultLeadMinutes,
        )

        /** What was typed wins over the user's defaults. */
        fun of(capture: Capture, settings: Settings) = TaskDraft(
            title = capture.title,
            description = capture.description,
            categoryId = capture.category?.id ?: settings.defaultCategoryId,
            priority = capture.priority ?: settings.defaultPriority,
            date = capture.date,
            times = capture.times,
            recurrence = capture.recurrence,
            leadMinutes = capture.leadMinutes.ifEmpty { if (capture.date != null) settings.defaultLeadMinutes else emptyList() },
        )

        fun of(details: TaskDetails): TaskDraft = with(details.task) {
            TaskDraft(
                title, description, categoryId, priority,
                // The editor shows the occurrence the user is looking at, not where a series once began.
                date = due?.date,
                times = if (schedule != null && schedule.times.size > 1) schedule.times else listOfNotNull(due?.time),
                recurrence = schedule?.recurrence, leadMinutes = leadMinutes, repeatMinutes = repeatMinutes, sound = sound, vibration = vibration,
                checklist = details.subtasks.mapIndexed { i, item -> DraftItem(i, item.title, item.isDone) },
            )
        }

        /** The category new tasks land in when nothing else decides. */
        fun fallbackCategory(categories: List<Category>): Long = categories.firstOrNull()?.id ?: 0
    }
}
