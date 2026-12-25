package com.nudge.app.ui.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nudge.app.di.AppContainer
import com.nudge.app.domain.model.Category
import com.nudge.app.domain.model.Priority
import com.nudge.app.domain.task.Agenda
import com.nudge.app.domain.task.AgendaItem
import com.nudge.app.domain.task.AgendaState
import com.nudge.app.ui.common.TaskInteractions
import com.nudge.app.ui.common.minutes
import com.nudge.app.ui.components.DayMarks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

data class CalendarState(
    val now: LocalDateTime,
    val snoozeMinutes: Int,
    val selected: LocalDate,
    /** The month in view with its neighbours, so swiping never reveals an empty grid. */
    val days: Map<LocalDate, List<AgendaItem>>,
    val marks: Map<LocalDate, DayMarks>,
    val deadlines: List<AgendaItem>,
    val categories: Map<Long, Category>,
)

@OptIn(ExperimentalCoroutinesApi::class)
class CalendarViewModel(private val container: AppContainer) : ViewModel() {

    val tasks = TaskInteractions(container)

    /** With today selected it is still today that is selected after midnight. Any other day stays put. */
    private data class Selection(private val date: LocalDate, private val madeOn: LocalDate) {
        fun on(today: LocalDate): LocalDate = if (date == madeOn) today else date
    }

    private val month = MutableStateFlow(YearMonth.from(container.clock.today()))
    private val selection = MutableStateFlow(container.clock.today().let { Selection(it, it) })

    private val history = month.flatMapLatest { month ->
        val (from, to) = range(month)
        container.tasks.log(from, to).map { month to it }
    }

    val state: StateFlow<CalendarState?> = combine(
        container.tasks.activeTasks, history, container.categories.categories, combine(container.settings.settings, container.clock.minutes(), ::Pair), selection,
    ) { active, (month, log), categories, (settings, now), selection ->
        val zone = container.clock.zone()
        val today = now.atZone(zone).toLocalDate()
        val (from, to) = range(month)
        val days = Agenda.build(active, log, from, to, now, zone)
        CalendarState(
            now = now.atZone(zone).toLocalDateTime(),
            snoozeMinutes = settings.snoozeMinutes,
            selected = selection.on(today),
            days = days,
            marks = days.mapValues { (_, items) -> marks(items) },
            deadlines = active.asSequence().filter { it.task.due != null && !it.task.isRepeating }.map { Agenda.open(it, now, zone) }
                .filter { it.slot.date > today && it.slot.date <= today.plusDays(DEADLINE_DAYS) }.sortedWith(Agenda.ORDER).take(DEADLINES_SHOWN).toList(),
            categories = categories.associateBy { it.id },
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun select(date: LocalDate) {
        selection.value = Selection(date, container.clock.today())
    }

    /** Called when a month has come to rest in view. The day shown below follows along. */
    fun showMonth(shown: YearMonth) {
        month.value = shown
        val today = container.clock.today()
        if (YearMonth.from(selection.value.on(today)) == shown) return
        select(if (YearMonth.from(today) == shown) today else shown.atDay(1))
    }

    private fun marks(items: List<AgendaItem>) = DayMarks(
        open = items.count { !it.isClosed },
        needsAttention = items.any { !it.isClosed && (it.isOverdue || it.task.priority == Priority.URGENT) },
        closed = items.count { it.state == AgendaState.DONE },
    )

    private fun range(month: YearMonth) = month.minusMonths(1).atDay(1).minusDays(7) to month.plusMonths(1).atEndOfMonth().plusDays(14)

    private companion object {
        const val DEADLINE_DAYS = 60L
        const val DEADLINES_SHOWN = 6
    }
}
