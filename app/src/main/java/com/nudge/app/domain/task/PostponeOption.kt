package com.nudge.app.domain.task

import com.nudge.app.domain.model.Slot
import com.nudge.app.domain.model.Task
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

/** A ready-made choice for "not now". */
data class PostponeOption(val label: String, val to: Slot) {

    companion object {
        private val EVENING: LocalTime = LocalTime.of(18, 0)

        /** Sensible moments to move [task] to, soonest first. The task keeps its time of day where that makes sense. */
        fun forTask(task: Task, now: LocalDateTime): List<PostponeOption> {
            val today = now.toLocalDate()
            val time = task.due?.time
            val options = mutableListOf<PostponeOption>()
            val inThreeHours = now.plusHours(3).let { it.withMinute(it.minute / 15 * 15).withSecond(0).withNano(0) }
            if (inThreeHours.toLocalDate() == today && inThreeHours.hour < 22) {
                options += PostponeOption("Later today", Slot(today, inThreeHours.toLocalTime()))
            }
            if (now.toLocalTime() < EVENING.minusHours(1)) options += PostponeOption("This evening", Slot(today, EVENING))
            options += PostponeOption("Tomorrow", Slot(today.plusDays(1), time))
            val saturday = today.with(TemporalAdjusters.next(DayOfWeek.SATURDAY))
            if (saturday > today.plusDays(1) && today.dayOfWeek < DayOfWeek.SATURDAY) options += PostponeOption("This weekend", Slot(saturday, time))
            options += PostponeOption("Next week", Slot(today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)), time))
            return options.distinctBy { it.to }
        }
    }
}
