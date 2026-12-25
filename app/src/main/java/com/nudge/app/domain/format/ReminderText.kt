package com.nudge.app.domain.format

import com.nudge.app.domain.model.Priority
import com.nudge.app.domain.model.Slot
import com.nudge.app.domain.model.Task
import com.nudge.app.domain.model.VibrationStyle
import com.nudge.app.domain.reminder.AlertKind
import com.nudge.app.domain.reminder.AlertPlanner
import com.nudge.app.domain.reminder.AlertPolicy
import java.time.Instant
import java.time.ZoneId

/** Says in plain words what Nudge is going to do, so the user never has to wonder whether it will remind them. */
class ReminderText(private val formats: Formats, private val policy: AlertPolicy) {

    /** "Reminds you today at 6:00 PM", or `null` when nothing is coming. */
    fun next(task: Task, now: Instant, zone: ZoneId): String? {
        val planned = AlertPlanner.plan(task, policy, now, zone) ?: return null
        val at = maxOf(planned.at, now).atZone(zone)
        val moment = formats.slotInSentence(Slot(at.toLocalDate(), at.toLocalTime()), now.atZone(zone).toLocalDate())
        return when (planned.kind) {
            AlertKind.SNOOZE_OVER -> "Snoozed until $moment"
            AlertKind.EARLY, AlertKind.DUE -> "Reminds you $moment"
            AlertKind.REPEAT -> "Reminds you again $moment"
        }
    }

    /** What happens if the reminder is ignored. */
    fun followUps(minutes: Int): String = when {
        minutes <= 0 -> "Reminds you once"
        policy.maxRepeats > 0 -> "If you miss it: every ${interval(minutes)}, up to ${Formats.plural(policy.maxRepeats, "time")}"
        else -> "If you miss it: every ${interval(minutes)} until it\u2019s done"
    }

    fun followUps(task: Task): String = followUps(AlertPlanner.repeatInterval(task, policy))

    /** "hour" rather than "1 hour", because it follows "every". */
    private fun interval(minutes: Int): String = everyLabel(formats, minutes)

    companion object {
        fun everyLabel(formats: Formats, minutes: Int): String = when (minutes) {
            60 -> "hour"
            1_440 -> "day"
            else -> formats.duration(minutes)
        }

        fun label(priority: Priority): String = when (priority) {
            Priority.LOW -> "Low"
            Priority.MEDIUM -> "Medium"
            Priority.HIGH -> "High"
            Priority.URGENT -> "Urgent"
        }

        fun label(style: VibrationStyle): String = when (style) {
            VibrationStyle.OFF -> "Off"
            VibrationStyle.SHORT -> "Short"
            VibrationStyle.DOUBLE -> "Double"
            VibrationStyle.LONG -> "Long"
            VibrationStyle.INSISTENT -> "Insistent"
        }
    }
}
