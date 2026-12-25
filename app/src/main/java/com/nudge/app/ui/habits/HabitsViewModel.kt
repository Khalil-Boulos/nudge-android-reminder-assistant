package com.nudge.app.ui.habits

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nudge.app.di.AppContainer
import com.nudge.app.domain.habit.HabitStats
import com.nudge.app.domain.habit.PeriodProgress
import com.nudge.app.domain.habit.Streak
import com.nudge.app.domain.model.Habit
import com.nudge.app.domain.model.HabitSchedule
import com.nudge.app.domain.model.HabitWithEntries
import com.nudge.app.ui.common.minutes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

/** How one day went for one habit. */
enum class DayState { DONE, PARTLY, OPEN, MISSED, FREE, AHEAD }

data class HabitDay(val date: LocalDate, val state: DayState, val count: Int, val progress: Float)

data class HabitCardState(val item: HabitWithEntries, val week: List<HabitDay>, val streak: Streak, val today: HabitDay) {
    val habit: Habit get() = item.habit
}

data class HabitsState(
    val today: LocalDate,
    /** Asked for today, open ones first. */
    val due: List<HabitCardState>,
    val resting: List<HabitCardState>,
    val archived: List<Habit>,
    /** Everything expected and done on each day of this week. */
    val week: List<Pair<LocalDate, PeriodProgress>>,
    val thisWeek: PeriodProgress,
) {
    val isEmpty: Boolean get() = due.isEmpty() && resting.isEmpty()
}

fun HabitStats.dayOf(habit: HabitWithEntries, date: LocalDate, today: LocalDate): HabitDay {
    val count = habit.countOn(date)
    val state = when {
        habit.isDoneOn(date) -> DayState.DONE
        count > 0 -> DayState.PARTLY
        date > today -> DayState.AHEAD
        !isExpectedOn(habit, date) -> DayState.FREE
        date == today -> DayState.OPEN
        // With "3 times a week" no single day is ever missed, only the week as a whole.
        habit.habit.schedule is HabitSchedule.TimesPerWeek -> DayState.FREE
        else -> DayState.MISSED
    }
    return HabitDay(date, state, count, habit.progressOn(date))
}

class HabitsViewModel(private val container: AppContainer) : ViewModel() {

    val state: StateFlow<HabitsState?> = combine(
        container.habits.habits, container.settings.settings.map { it.firstDayOfWeek }.distinctUntilChanged(),
        container.clock.minutes().map { it.atZone(container.clock.zone()).toLocalDate() }.distinctUntilChanged(),
    ) { habits, weekStart, today ->
        val stats = HabitStats(weekStart)
        val (archived, active) = habits.partition { it.habit.isArchived }
        val monday = stats.weekOf(today)
        val dates = (0L..6L).map(monday::plusDays)
        val cards = active.map { habit -> HabitCardState(habit, dates.map { stats.dayOf(habit, it, today) }, stats.currentStreak(habit, today), stats.dayOf(habit, today, today)) }
        val (due, resting) = cards.partition { stats.isExpectedOn(it.item, today) }
        HabitsState(
            today = today,
            due = due.sortedBy { it.today.state == DayState.DONE },
            resting = resting,
            archived = archived.map { it.habit },
            week = dates.map { date ->
                val expected = active.filter { date <= today && stats.isExpectedOn(it, date) }
                date to PeriodProgress(expected.count { it.isDoneOn(date) }, expected.size)
            },
            thisWeek = active.map { stats.progress(it, monday, monday.plusDays(6), today) }.let { all -> PeriodProgress(all.sumOf { it.done }, all.sumOf { it.expected }) },
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val interactions = HabitInteractions(container)
}

/** What every habit card and screen can do; runs in the app's scope so nothing is lost when the user leaves. */
class HabitInteractions(private val container: AppContainer) {

    /** One more towards the goal; tapping a finished day starts it over. */
    fun tap(habit: Habit, day: HabitDay) = launch {
        container.habitActions.setCount(habit.id, day.date, if (day.state == DayState.DONE) 0 else day.count + 1)
    }

    fun setCount(habit: Habit, date: LocalDate, count: Int) = launch { container.habitActions.setCount(habit.id, date, count) }

    fun setArchived(habit: Habit, isArchived: Boolean) = launch {
        container.habitActions.setArchived(habit.id, isArchived)
        val text = if (isArchived) "${habit.name} is archived" else "${habit.name} is back"
        container.messages.show(text, "Undo") { container.habitActions.setArchived(habit.id, !isArchived) }
    }

    fun delete(habit: Habit) = launch {
        val deleted = container.habitActions.delete(habit.id) ?: return@launch
        container.messages.show("Deleted", "Undo") { container.habitActions.restore(deleted) }
    }

    private fun launch(block: suspend () -> Unit) {
        container.scope.launch { block() }
    }
}
