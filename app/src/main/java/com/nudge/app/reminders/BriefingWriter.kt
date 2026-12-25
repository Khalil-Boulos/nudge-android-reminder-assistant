package com.nudge.app.reminders

import com.nudge.app.data.repository.HabitRepository
import com.nudge.app.data.repository.TaskRepository
import com.nudge.app.domain.AppClock
import com.nudge.app.domain.format.Formats
import com.nudge.app.domain.habit.HabitStats
import com.nudge.app.domain.model.TaskWithSubtasks
import com.nudge.app.domain.settings.Settings
import com.nudge.app.domain.task.Agenda
import com.nudge.app.domain.task.AgendaItem
import com.nudge.app.domain.task.AgendaState
import kotlinx.coroutines.flow.first
import java.time.Duration

/** Puts the day into a sentence or two: what is ahead in the morning, what is still open in the evening. */
class BriefingWriter(private val clock: AppClock, private val formats: () -> Formats = { Formats() }) {

    /** `null` when there is nothing worth interrupting for. */
    suspend fun write(kind: Briefing.Kind, tasks: TaskRepository, habits: HabitRepository, settings: Settings): Briefing? {
        val now = clock.now()
        val zone = clock.zone()
        val today = clock.today()
        val active: List<TaskWithSubtasks> = tasks.activeTasks.first()
        val agenda = Agenda.build(active, emptyList(), today, today, now, zone)[today].orEmpty()
        val overdue = active.map { Agenda.open(it, now, zone) }.filter { it.isOverdue }
        val open = agenda.filter { !it.isOverdue && !it.isClosed }
        val stats = HabitStats(settings.firstDayOfWeek)
        val habitsLeft = habits.active().filter { stats.isExpectedOn(it, today) && !it.isDoneOn(today) }
        val name = settings.userName.takeIf { it.isNotBlank() }?.let { ", $it" }.orEmpty()

        return when (kind) {
            Briefing.Kind.MORNING -> {
                if (open.isEmpty() && overdue.isEmpty()) return null
                val parts = listOfNotNull(
                    open.size.takeIf { it > 0 }?.let { Formats.plural(it, "task") + " today" },
                    overdue.size.takeIf { it > 0 }?.let { "$it overdue" },
                    habitsLeft.size.takeIf { it > 0 }?.let { Formats.plural(it, "habit") },
                )
                Briefing(kind, "Good morning$name", parts.joinToString(", "), lines(overdue) + lines(open))
            }

            Briefing.Kind.EVENING -> {
                val left = overdue + open.filter { it.state == AgendaState.OPEN }
                if (left.isEmpty() && habitsLeft.isEmpty()) return null
                val parts = listOfNotNull(
                    left.size.takeIf { it > 0 }?.let { Formats.plural(it, "task") },
                    habitsLeft.size.takeIf { it > 0 }?.let { Formats.plural(it, "habit") },
                )
                Briefing(kind, "Before you wrap up$name", parts.joinToString(" and ") + " still open", lines(left) + habitsLeft.map { it.habit.name })
            }
        }
    }

    private fun lines(items: List<AgendaItem>): List<String> {
        val today = clock.today()
        return items.map { item ->
            val time = item.slot.time
            when {
                item.slot.date < today -> "${item.task.title} (${formats().dayInSentence(item.slot.date, today)})"
                time != null -> "${formats().time(time)}  ${item.task.title}"
                else -> item.task.title
            }
        }
    }

    companion object {
        /** How late a briefing may arrive and still help, e.g. when the phone was off. */
        val STILL_USEFUL: Duration = Duration.ofHours(3)
    }
}
