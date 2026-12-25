package com.nudge.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nudge.app.di.AppContainer
import com.nudge.app.domain.habit.HabitStats
import com.nudge.app.domain.habit.Streak
import com.nudge.app.domain.insight.Insight
import com.nudge.app.domain.insight.InsightEngine
import com.nudge.app.domain.model.Category
import com.nudge.app.domain.model.Habit
import com.nudge.app.domain.model.HabitWithEntries
import com.nudge.app.domain.model.LoggedTask
import com.nudge.app.domain.model.TaskWithSubtasks
import com.nudge.app.domain.settings.Settings
import com.nudge.app.domain.task.Agenda
import com.nudge.app.domain.task.AgendaItem
import com.nudge.app.domain.task.AgendaState
import com.nudge.app.domain.task.DaySummary
import com.nudge.app.ui.common.TaskInteractions
import com.nudge.app.ui.common.minutes
import com.nudge.app.ui.components.TrackMark
import com.nudge.app.ui.components.TrackState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

data class HabitToday(val habit: Habit, val count: Int, val streak: Streak) {
    val isDone: Boolean get() = count >= habit.target
    val progress: Float get() = (count.toFloat() / habit.target).coerceIn(0f, 1f)
}

data class HomeState(
    val now: LocalDateTime,
    val userName: String,
    val snoozeMinutes: Int,
    val summary: DaySummary,
    val marks: List<TrackMark>,
    /** The next reminder still to come today. */
    val next: AgendaItem?,
    val overdue: List<AgendaItem>,
    val today: List<AgendaItem>,
    val closedToday: List<AgendaItem>,
    val upcoming: List<AgendaItem>,
    val habits: List<HabitToday>,
    val insight: Insight?,
    val categories: Map<Long, Category>,
    val hasAnyTask: Boolean,
)

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(private val container: AppContainer) : ViewModel() {

    val tasks = TaskInteractions(container)

    private class Data(val active: List<TaskWithSubtasks>, val history: List<LoggedTask>, val habits: List<HabitWithEntries>, val categories: List<Category>)

    private val history = container.clock.minutes().map { it.atZone(container.clock.zone()).toLocalDate() }.distinctUntilChanged()
        .flatMapLatest { today -> container.tasks.log(today.minusDays(HISTORY_DAYS), today) }

    private val data = combine(container.tasks.activeTasks, history, container.habits.habits, container.categories.categories, ::Data)

    val state: StateFlow<HomeState?> = combine(data, container.settings.settings, container.clock.minutes()) { data, settings, now ->
        build(data, settings, now, container.clock.zone())
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private fun build(data: Data, settings: Settings, now: Instant, zone: ZoneId): HomeState {
        val local = now.atZone(zone).toLocalDateTime()
        val today = local.toLocalDate()
        val stats = HabitStats(settings.firstDayOfWeek)

        val day = Agenda.build(data.active, data.history, today, today, now, zone)[today].orEmpty()
        val open = data.active.map { Agenda.open(it, now, zone) }.filter { it.task.due != null }
        val overdue = open.filter { it.isOverdue }.sortedWith(Agenda.ORDER)
        val ahead = day.filter { !it.isClosed && !it.isOverdue }
        val done = day.filter { it.state == AgendaState.DONE }
        val tomorrow = Agenda.build(data.active, emptyList(), today.plusDays(1), today.plusDays(1), now, zone)[today.plusDays(1)].orEmpty()

        return HomeState(
            now = local,
            userName = settings.userName.trim(),
            snoozeMinutes = settings.snoozeMinutes,
            summary = DaySummary(remaining = ahead.size, completed = done.size, overdue = overdue.size),
            marks = marks(day, zone),
            next = ahead.firstOrNull { it.slot.time != null },
            overdue = overdue,
            today = ahead,
            closedToday = day.filter { it.isClosed && it.state != AgendaState.MISSED },
            upcoming = open.filter { it.slot.date > today }.sortedWith(Agenda.ORDER).take(UPCOMING),
            habits = data.habits.filter { !it.habit.isArchived && stats.isExpectedOn(it, today) }
                .map { HabitToday(it.habit, it.countOn(today), stats.currentStreak(it, today)) }
                .sortedBy { it.isDone },
            insight = InsightEngine(stats).pick(
                InsightEngine.Input(data.active.map { it.task }, data.history, data.habits, tomorrow.size, settings.dismissedInsights, now, zone),
            ),
            categories = data.categories.associateBy { it.id },
            hasAnyTask = data.active.isNotEmpty() || data.history.isNotEmpty(),
        )
    }

    /** Where today's timed tasks sit on the day track. Finished ones show when they were finished. */
    private fun marks(day: List<AgendaItem>, zone: ZoneId): List<TrackMark> = day.mapNotNull { item ->
        when {
            item.state == AgendaState.DONE -> item.entry?.let { TrackMark(it.at.atZone(zone).toLocalTime(), TrackState.DONE) }
            item.isClosed -> null
            else -> item.slot.time?.let { TrackMark(it, if (item.isOverdue) TrackState.OVERDUE else TrackState.OPEN) }
        }
    }

    fun checkIn(habit: HabitToday) {
        container.scope.launch {
            val today = container.clock.today()
            // A finished habit is reset by another tap, so a slip of the finger is easy to take back.
            if (habit.isDone) container.habitActions.setCount(habit.habit.id, today, 0) else container.habitActions.checkIn(habit.habit.id)
        }
    }

    fun checkIn(habitId: Long) {
        container.scope.launch { container.habitActions.checkIn(habitId) }
    }

    fun moveToTime(taskId: Long, time: LocalTime) {
        container.scope.launch {
            container.taskActions.changeTime(taskId, time)
            container.messages.show("Moved to ${container.formats().time(time)}")
        }
    }

    fun dismiss(insight: Insight) {
        container.scope.launch {
            // The most recent ones are enough: older keys refer to days and states that will not come back.
            container.settings.update { it.copy(dismissedInsights = (it.dismissedInsights.toList() + insight.key).takeLast(60).toSet()) }
        }
    }

    private companion object {
        const val HISTORY_DAYS = 45L
        const val UPCOMING = 5
    }
}
