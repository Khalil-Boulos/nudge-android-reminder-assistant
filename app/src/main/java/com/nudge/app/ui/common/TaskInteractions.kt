package com.nudge.app.ui.common

import com.nudge.app.di.AppContainer
import com.nudge.app.domain.format.Formats
import com.nudge.app.domain.model.LogEntry
import com.nudge.app.domain.model.LoggedTask
import com.nudge.app.domain.model.Outcome
import com.nudge.app.domain.model.Slot
import com.nudge.app.domain.model.Task
import com.nudge.app.domain.task.AgendaItem
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * What every list, card and sheet does with a task: act right away, then confirm and offer the way back.
 * Runs in the app's scope, so leaving the screen never loses an action.
 */
class TaskInteractions(private val container: AppContainer) {
    private val actions get() = container.taskActions
    private val messages get() = container.messages

    fun complete(task: Task) = run {
        val change = actions.complete(task.id) ?: return@run
        val next = change.after.takeIf { it.isActive }?.due
        val text = if (next == null) "Done" else "Done. Next: " + container.formats().slot(next, container.clock.today())
        messages.show(text, "Undo") { actions.undo(change) }
    }

    fun skip(task: Task) = run {
        val change = actions.skip(task.id) ?: return@run
        val next = change.after.takeIf { it.isActive }?.due
        val text = if (next == null) "Skipped" else "Skipped. Next: " + container.formats().slot(next, container.clock.today())
        messages.show(text, "Undo") { actions.undo(change) }
    }

    fun postpone(task: Task, to: Slot) = run {
        val change = actions.postpone(task.id, to) ?: return@run
        messages.show("Moved to " + container.formats().slotInSentence(to, container.clock.today()), "Undo") { actions.undo(change) }
    }

    fun snooze(task: Task, minutes: Int) = run {
        actions.snooze(task.id, minutes)
        messages.show("I’ll remind you in ${Formats().duration(minutes)}")
    }

    fun delete(task: Task) = run {
        val deleted = actions.delete(task.id) ?: return@run
        messages.show("Deleted", "Undo") { actions.restore(deleted) }
    }

    fun reopen(item: AgendaItem) = run {
        // Search results come without their history, so look up how the task was closed.
        val entry = item.entry ?: lastClosed(item.task.id) ?: return@run
        actions.reopen(LoggedTask(entry, item.task))
        messages.show("Open again")
    }

    fun reopen(task: Task) = run {
        actions.reopen(LoggedTask(lastClosed(task.id) ?: return@run, task))
        messages.show("Open again")
    }

    private suspend fun lastClosed(id: Long): LogEntry? = container.tasks.findDetails(id)?.log
        ?.filter { it.outcome == Outcome.COMPLETED || it.outcome == Outcome.SKIPPED }?.maxByOrNull { it.at }

    fun moveOverdue(to: LocalDate) = run {
        val changes = actions.moveOverdue(to)
        if (changes.isEmpty()) return@run
        val day = container.formats().dayInSentence(to, container.clock.today())
        messages.show("${Formats.plural(changes.size, "task")} moved to $day", "Undo") { actions.undoAll(changes) }
    }

    private fun run(block: suspend () -> Unit) {
        container.scope.launch { block() }
    }
}
