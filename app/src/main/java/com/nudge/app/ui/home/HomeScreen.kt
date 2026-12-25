package com.nudge.app.ui.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.nudge.app.domain.format.Formats
import com.nudge.app.domain.insight.Insight
import com.nudge.app.domain.task.AgendaItem
import com.nudge.app.platform.ReminderHealth
import com.nudge.app.ui.common.LocalFormats
import com.nudge.app.ui.components.EmptyState
import com.nudge.app.ui.components.MaxContentWidth
import com.nudge.app.ui.components.NudgeCard
import com.nudge.app.ui.components.Scene
import com.nudge.app.ui.components.ScreenPadding
import com.nudge.app.ui.components.SectionHeader
import com.nudge.app.ui.components.TaskCard
import com.nudge.app.ui.components.TaskCardActions
import com.nudge.app.ui.components.TextAction
import com.nudge.app.ui.tasks.LaterActions
import com.nudge.app.ui.tasks.LaterSheet
import com.nudge.app.ui.tasks.TaskView
import com.nudge.app.ui.theme.NudgeTheme
import java.time.LocalDate

/** Everything the dashboard can lead to. */
class HomeNavigation(
    val openTask: (Long) -> Unit,
    val openTasks: (TaskView) -> Unit,
    val openHabit: (Long) -> Unit,
    val openHabits: () -> Unit,
    val openDay: (LocalDate) -> Unit,
    val openHealth: () -> Unit,
    /** Opens quick capture, optionally with something already typed. */
    val capture: (String) -> Unit,
)

@Composable
fun HomeScreen(
    state: HomeState?, health: ReminderHealth?, viewModel: HomeViewModel, navigation: HomeNavigation, contentPadding: PaddingValues,
    list: LazyListState = rememberLazyListState(),
) {
    if (state == null) return
    var later by remember { mutableStateOf<AgendaItem?>(null) }
    val actions = remember(viewModel, navigation) {
        TaskCardActions(
            onOpen = { navigation.openTask(it.task.id) }, onComplete = { viewModel.tasks.complete(it.task) },
            onReopen = viewModel.tasks::reopen, onLater = { later = it },
        )
    }
    HomeContent(
        state, health, actions, navigation, contentPadding, list,
        onInsight = { insight ->
            when (insight) {
                is Insight.OverduePileUp -> viewModel.tasks.moveOverdue(state.now.toLocalDate())
                is Insight.OftenPostponed -> navigation.openTask(insight.task.id)
                is Insight.BetterTime -> viewModel.moveToTime(insight.task.id, insight.suggested)
                is Insight.StreakAtRisk -> viewModel.checkIn(insight.habit.id)
                is Insight.BusyDayAhead -> navigation.openDay(insight.date)
            }
        },
        onDismissInsight = viewModel::dismiss,
        onCheckIn = viewModel::checkIn,
        onMoveOverdue = { viewModel.tasks.moveOverdue(state.now.toLocalDate()) },
    )
    later?.let { item ->
        LaterSheet(
            item.task, state.now, state.snoozeMinutes,
            LaterActions({ viewModel.tasks.snooze(item.task, it) }, { viewModel.tasks.postpone(item.task, it) }, { viewModel.tasks.skip(item.task) }),
            onDismiss = { later = null },
        )
    }
}

@Composable
fun HomeContent(
    state: HomeState,
    health: ReminderHealth?,
    actions: TaskCardActions,
    navigation: HomeNavigation,
    contentPadding: PaddingValues,
    list: LazyListState,
    onInsight: (Insight) -> Unit,
    onDismissInsight: (Insight) -> Unit,
    onCheckIn: (HabitToday) -> Unit,
    onMoveOverdue: () -> Unit,
) {
    val today = state.now.toLocalDate()
    var showsClosed by rememberSaveable { mutableStateOf(false) }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            Modifier.widthIn(max = MaxContentWidth).fillMaxSize(),
            state = list,
            contentPadding = PaddingValues(
                start = ScreenPadding, end = ScreenPadding,
                top = contentPadding.calculateTopPadding() + 14.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "greeting") { Greeting(state) }
            if (health?.hasProblem == true) item(key = "health") { HealthBanner(health, navigation.openHealth, Modifier.animateItem()) }
            item(key = "hero") { HeroCard(state, navigation.openTasks, Modifier.padding(top = 4.dp)) }
            state.insight?.let { insight ->
                item(key = "insight/" + insight.key) { InsightCard(insight, { onInsight(insight) }, { onDismissInsight(insight) }, Modifier.animateItem()) }
            }
            if (state.overdue.isNotEmpty()) {
                section("overdue", "Overdue", state.overdue.size, isAlarming = true) { TextAction("Move to today", onMoveOverdue) }
                tasks("overdue", state.overdue, state, today, actions)
            }
            when {
                !state.hasAnyTask -> item(key = "first") { FirstTask(navigation.capture) }
                state.today.isNotEmpty() -> {
                    section("today", "Today", state.today.size)
                    tasks("today", state.today, state, today, actions)
                }
                state.overdue.isEmpty() -> item(key = "clear") { NothingLeft(state) }
            }
            if (state.closedToday.isNotEmpty()) {
                item(key = "closed-header") { ClosedHeader(state.closedToday.size, showsClosed) { showsClosed = !showsClosed } }
                if (showsClosed) tasks("closed", state.closedToday, state, today, actions)
            }
            if (state.habits.isNotEmpty()) {
                section("habits", "Habits") { TextAction("All", navigation.openHabits) }
                item(key = "habits") { HabitStrip(state.habits, onCheckIn, navigation.openHabit) }
            }
            if (state.upcoming.isNotEmpty()) {
                section("upcoming", "Coming up") { TextAction("All", { navigation.openTasks(TaskView.UPCOMING) }) }
                tasks("upcoming", state.upcoming, state, today, actions, showDay = true)
            }
        }
    }
}

private fun LazyListScope.section(key: String, title: String, count: Int? = null, isAlarming: Boolean = false, trailing: @Composable () -> Unit = {}) {
    item(key = "section/$key") {
        SectionHeader(
            title, Modifier.animateItem().padding(top = 6.dp), count,
            titleColor = if (isAlarming) NudgeTheme.colors.signalText else NudgeTheme.colors.ink, trailing = { trailing() },
        )
    }
}

private fun LazyListScope.tasks(section: String, items: List<AgendaItem>, state: HomeState, today: LocalDate, actions: TaskCardActions, showDay: Boolean = false) {
    items(items, key = { "$section/${it.key}" }) { item ->
        TaskCard(item, state.categories[item.task.categoryId], today, actions, Modifier.animateItem(), showDay)
    }
}

@Composable
private fun Greeting(state: HomeState) {
    val formats = LocalFormats.current
    Column(Modifier.padding(horizontal = 4.dp)) {
        Text(formats.longDay(state.now.toLocalDate()), style = MaterialTheme.typography.bodyMedium, color = NudgeTheme.colors.inkSecondary)
        val name = if (state.userName.isEmpty()) "" else ", ${state.userName}"
        Text(
            Formats.greeting(state.now.toLocalTime()) + name, style = MaterialTheme.typography.headlineLarge, color = NudgeTheme.colors.ink,
            modifier = Modifier.padding(top = 2.dp).semantics { heading() },
        )
    }
}

@Composable
private fun ClosedHeader(count: Int, isExpanded: Boolean, onToggle: () -> Unit) {
    val colors = NudgeTheme.colors
    Row(
        Modifier.padding(top = 2.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onToggle).heightIn(min = 44.dp).padding(start = 4.dp, end = 10.dp)
            .semantics { stateDescription = if (isExpanded) "Expanded" else "Collapsed" },
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("$count finished today", style = MaterialTheme.typography.labelLarge, color = colors.inkSecondary)
        val turn by animateFloatAsState(if (isExpanded) 180f else 0f, label = "turn")
        Icon(Icons.Rounded.ExpandMore, contentDescription = null, tint = colors.inkSecondary, modifier = Modifier.size(20.dp).rotate(turn))
    }
}

@Composable
private fun NothingLeft(state: HomeState) {
    val hasFinished = state.summary.completed > 0
    NudgeCard(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        EmptyState(
            if (hasFinished) Scene.CLEAR else Scene.NUDGE,
            if (hasFinished) "That\u2019s everything for today" else "Nothing planned for today",
            if (hasFinished) "You finished ${Formats.plural(state.summary.completed, "task")}. Enjoy the rest of your day." else "Add something below, or enjoy the quiet.",
        )
    }
}

/** The very first visit: shows what a sentence can do, one tap away from trying it. */
@Composable
private fun FirstTask(capture: (String) -> Unit) {
    NudgeCard(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        EmptyState(Scene.NUDGE, "What shouldn\u2019t slip your mind?", "Write it the way you would say it. Nudge works out the day, the time and the rest.") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                EXAMPLES.forEach { example -> ExampleChip(example) { capture(example) } }
            }
        }
    }
}

private val EXAMPLES = listOf("Study at 7 PM", "Pay the internet bill tomorrow", "Call grandma every Sunday")

