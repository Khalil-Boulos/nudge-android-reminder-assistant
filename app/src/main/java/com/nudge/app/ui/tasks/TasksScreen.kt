package com.nudge.app.ui.tasks

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.nudge.app.domain.format.ReminderText
import com.nudge.app.domain.model.Priority
import com.nudge.app.domain.task.AgendaItem
import com.nudge.app.ui.common.LocalFormats
import com.nudge.app.ui.components.ButtonKind
import com.nudge.app.ui.components.ChoiceChip
import com.nudge.app.ui.components.Dot
import com.nudge.app.ui.components.EmptyState
import com.nudge.app.ui.components.Hairline
import com.nudge.app.ui.components.NudgeButton
import com.nudge.app.ui.components.NudgeSheet
import com.nudge.app.ui.components.OptionRow
import com.nudge.app.ui.components.PlainField
import com.nudge.app.ui.components.RoundIconButton
import com.nudge.app.ui.components.Scene
import com.nudge.app.ui.components.ScreenPadding
import com.nudge.app.ui.components.SectionHeader
import com.nudge.app.ui.components.SheetRow
import com.nudge.app.ui.components.TabList
import com.nudge.app.ui.components.TabTitle
import com.nudge.app.ui.components.TaskCard
import com.nudge.app.ui.components.TaskCardActions
import com.nudge.app.ui.components.TextAction
import com.nudge.app.ui.components.fullBleed
import com.nudge.app.ui.theme.NudgeTheme
import java.time.LocalDate

@Composable
fun TasksScreen(
    state: TasksState?, query: String, viewModel: TasksViewModel, openTask: (Long) -> Unit, addTask: () -> Unit, contentPadding: PaddingValues,
    list: LazyListState = rememberLazyListState(),
) {
    if (state == null) return
    var later by remember { mutableStateOf<AgendaItem?>(null) }
    var isFiltering by remember { mutableStateOf(false) }
    val today = state.now.toLocalDate()
    val actions = remember(viewModel) {
        TaskCardActions(
            onOpen = { openTask(it.task.id) }, onComplete = { viewModel.tasks.complete(it.task) },
            onReopen = viewModel.tasks::reopen, onLater = { later = it },
        )
    }
    val categories = remember(state.categories) { state.categories.associateBy { it.id } }
    // A different list starts at its top; coming back from a task must not lose the place.
    val shown = "${state.view}/${state.isSearching}"
    var lastShown by rememberSaveable { mutableStateOf(shown) }
    LaunchedEffect(shown) {
        if (shown != lastShown) list.scrollToItem(0)
        lastShown = shown
    }

    TabList(contentPadding, state = list) {
        item(key = "title") {
            TabTitle("Tasks") {
                Box(contentAlignment = Alignment.TopEnd) {
                    RoundIconButton(Icons.Rounded.Tune, if (state.filter.isActive) "Filter and sort, active" else "Filter and sort", { isFiltering = true })
                    if (state.filter.isActive) Dot(NudgeTheme.colors.signal, Modifier.padding(10.dp), size = 8.dp)
                }
            }
        }
        item(key = "search") { SearchField(query, viewModel::search) }
        if (!state.isSearching) item(key = "views") { ViewChips(state, viewModel::show) }
        if (state.filter.isActive) item(key = "filter") { ActiveFilter(state) { viewModel.setFilter { TaskFilter(sort = it.sort) } } }

        if (state.sections.isEmpty()) {
            item(key = "empty/${state.view}/${state.isSearching}") { NothingHere(state, query, addTask, showOpen = { viewModel.show(TaskView.ALL) }) }
        }
        state.sections.forEach { section ->
            sectionHeader(section, state, today, onMoveOverdue = { viewModel.tasks.moveOverdue(today) })
            val showDay = section.title is SectionTitle.None || section.title is SectionTitle.Open || section.title is SectionTitle.Finished
            items(section.items, key = { "${section.title}/${it.key}" }) { item ->
                TaskCard(item, categories[item.task.categoryId], today, actions, Modifier.animateItem(), showDay)
            }
        }
    }

    later?.let { item ->
        LaterSheet(
            item.task, state.now, state.snoozeMinutes,
            LaterActions({ viewModel.tasks.snooze(item.task, it) }, { viewModel.tasks.postpone(item.task, it) }, { viewModel.tasks.skip(item.task) }),
            onDismiss = { later = null },
        )
    }
    if (isFiltering) FilterSheet(state, viewModel::setFilter) { isFiltering = false }
}

private fun LazyListScope.sectionHeader(section: TaskSection, state: TasksState, today: LocalDate, onMoveOverdue: () -> Unit) {
    if (section.title is SectionTitle.None && state.view != TaskView.OVERDUE) return
    item(key = "header/${section.title}") {
        val formats = LocalFormats.current
        val colors = NudgeTheme.colors
        val modifier = Modifier.animateItem().padding(top = 6.dp)
        when (val title = section.title) {
            SectionTitle.Overdue, SectionTitle.None ->
                SectionHeader("Overdue", modifier, section.items.size, titleColor = colors.signalText) { TextAction("Move to today", onMoveOverdue) }
            SectionTitle.Anytime -> SectionHeader("Anytime", modifier, section.items.size)
            SectionTitle.Open -> SectionHeader("Open", modifier, section.items.size)
            SectionTitle.Finished -> SectionHeader("Finished", modifier, section.items.size)
            is SectionTitle.Day -> {
                val isFar = title.date > today.plusDays(1)
                SectionHeader(formats.day(title.date, today), modifier, section.items.size.takeIf { !isFar }) {
                    if (isFar) Text(formats.countdown(title.date, today), style = MaterialTheme.typography.bodySmall, color = colors.inkSecondary, modifier = Modifier.padding(end = 12.dp))
                }
            }
        }
    }
}

@Composable
fun SearchField(query: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, placeholder: String = "Search tasks and notes") {
    val colors = NudgeTheme.colors
    val focus = LocalFocusManager.current
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.inset).heightIn(min = 52.dp).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, contentDescription = null, tint = colors.inkSecondary, modifier = Modifier.size(22.dp))
        PlainField(
            query, onChange, placeholder, Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 14.dp), singleLine = true,
            imeAction = ImeAction.Search, onImeAction = { focus.clearFocus() }, maxLength = 200,
        )
        if (query.isNotEmpty()) RoundIconButton(Icons.Rounded.Close, "Clear search", { onChange(""); focus.clearFocus() }, tint = colors.inkSecondary, iconSize = 20.dp)
    }
}

@Composable
private fun ViewChips(state: TasksState, onSelect: (TaskView) -> Unit) {
    Row(
        Modifier.fullBleed().horizontalScroll(rememberScrollState()).padding(horizontal = ScreenPadding, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TaskView.entries.forEach { view ->
            ChoiceChip(view.label, isSelected = view == state.view, onClick = { onSelect(view) }, count = state.counts[view])
        }
    }
}

@Composable
private fun ActiveFilter(state: TasksState, onClear: () -> Unit) {
    val names = state.categories.filter { it.id in state.filter.categories }.map { it.name } + state.filter.priorities.sortedDescending().map { it.label() }
    Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Showing ${names.joinToString()}", style = MaterialTheme.typography.bodyMedium, color = NudgeTheme.colors.inkSecondary, modifier = Modifier.weight(1f))
        TextAction("Clear", onClear)
    }
}

@Composable
private fun NothingHere(state: TasksState, query: String, addTask: () -> Unit, showOpen: () -> Unit) {
    val add: @Composable () -> Unit = { NudgeButton("Add a task", addTask) }
    when {
        state.isSearching -> EmptyState(Scene.SEARCH, "No match for \u201C${query.trim()}\u201D", "Titles, details, checklists and notes were searched.")
        state.filter.isActive -> EmptyState(Scene.SEARCH, "Nothing matches this filter", "There may be more in another view.")
        state.view == TaskView.TODAY && (state.counts[TaskView.ALL] ?: 0) > 0 ->
            EmptyState(Scene.CLEAR, "Nothing left for today", "Everything else can wait for its day.") { NudgeButton("See all tasks", showOpen, kind = ButtonKind.SECONDARY) }
        state.view == TaskView.TODAY -> EmptyState(Scene.NUDGE, "A clear day", "Add what you want to be reminded of.", action = add)
        state.view == TaskView.UPCOMING -> EmptyState(Scene.CALENDAR, "Nothing coming up", "Tasks for the days ahead gather here.", action = add)
        state.view == TaskView.OVERDUE -> EmptyState(Scene.CLEAR, "Nothing is overdue", "You\u2019re on top of everything.")
        state.view == TaskView.COMPLETED -> EmptyState(Scene.HABITS, "Nothing finished yet", "Completed tasks are kept here, day by day.")
        else -> EmptyState(Scene.NUDGE, "No open tasks", "Add what you want to be reminded of.", action = add)
    }
}

fun Priority.label(): String = ReminderText.label(this)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterSheet(state: TasksState, onChange: ((TaskFilter) -> TaskFilter) -> Unit, onDismiss: () -> Unit) {
    val filter = state.filter
    fun <T> Set<T>.toggle(value: T) = if (value in this) this - value else this + value
    NudgeSheet(onDismiss, title = "Filter and sort") { sheet ->
        val label = @Composable { text: String ->
            Text(text, style = MaterialTheme.typography.labelLarge, color = NudgeTheme.colors.inkSecondary, modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 14.dp, bottom = 8.dp))
        }
        Column {
            label("Category")
            FlowRow(Modifier.padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                state.categories.forEach { category ->
                    ChoiceChip(
                        category.name, category.id in filter.categories, { onChange { it.copy(categories = it.categories.toggle(category.id)) } },
                        dot = NudgeTheme.tone(category.color).fill, isToggle = true,
                    )
                }
            }
            label("Priority")
            FlowRow(Modifier.padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Priority.entries.forEach { priority ->
                    ChoiceChip(priority.label(), priority in filter.priorities, { onChange { it.copy(priorities = it.priorities.toggle(priority)) } }, isToggle = true)
                }
            }
            Hairline(Modifier.padding(top = 18.dp))
            label("Sort by")
            TaskSort.entries.forEach { sort -> OptionRow(sort.label, filter.sort == sort, { onChange { it.copy(sort = sort) } }) }
            SheetRow(Modifier.padding(top = 12.dp)) {
                NudgeButton("Reset", { onChange { TaskFilter() } }, Modifier.weight(1f), ButtonKind.SECONDARY, enabled = filter != TaskFilter())
                NudgeButton("Show tasks", { sheet.close(onDismiss) }, Modifier.weight(1.4f))
            }
        }
    }
}
