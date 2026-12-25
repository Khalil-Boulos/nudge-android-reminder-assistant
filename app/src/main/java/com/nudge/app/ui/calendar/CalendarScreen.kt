package com.nudge.app.ui.calendar

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nudge.app.domain.format.Formats
import com.nudge.app.domain.task.AgendaItem
import com.nudge.app.ui.common.LocalFormats
import com.nudge.app.ui.components.DayMarks
import com.nudge.app.ui.components.Dot
import com.nudge.app.ui.components.EmptyState
import com.nudge.app.ui.components.Hairline
import com.nudge.app.ui.components.MonthGrid
import com.nudge.app.ui.components.NudgeCard
import com.nudge.app.ui.components.RoundIconButton
import com.nudge.app.ui.components.Scene
import com.nudge.app.ui.components.SectionHeader
import com.nudge.app.ui.components.TabList
import com.nudge.app.ui.components.TabTitle
import com.nudge.app.ui.components.TaskCard
import com.nudge.app.ui.components.TaskCardActions
import com.nudge.app.ui.components.TextAction
import com.nudge.app.ui.components.WeekdayNames
import com.nudge.app.ui.components.monthHeight
import com.nudge.app.ui.components.monthWeeks
import com.nudge.app.ui.tasks.LaterActions
import com.nudge.app.ui.tasks.LaterSheet
import com.nudge.app.ui.theme.NudgeTheme
import com.nudge.app.ui.theme.medium
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.abs

private val FirstMonth: YearMonth = YearMonth.of(2000, 1)
private const val MONTHS = 1_800

private fun pageOf(month: YearMonth) = ChronoUnit.MONTHS.between(FirstMonth, month).toInt().coerceIn(0, MONTHS - 1)
private fun monthOf(page: Int): YearMonth = FirstMonth.plusMonths(page.toLong())

@Composable
fun CalendarScreen(
    state: CalendarState?, viewModel: CalendarViewModel, openTask: (Long) -> Unit, addOn: (LocalDate) -> Unit, contentPadding: PaddingValues,
    list: LazyListState = rememberLazyListState(),
) {
    if (state == null) return
    val colors = NudgeTheme.colors
    val formats = LocalFormats.current
    val today = state.now.toLocalDate()
    val scope = rememberCoroutineScope()
    var later by remember { mutableStateOf<AgendaItem?>(null) }
    val actions = remember(viewModel) {
        TaskCardActions(
            onOpen = { openTask(it.task.id) }, onComplete = { viewModel.tasks.complete(it.task) },
            onReopen = viewModel.tasks::reopen, onLater = { later = it },
        )
    }

    // The pager decides which month is shown, the view model which day is selected; each follows the other.
    val pager = rememberPagerState(pageOf(YearMonth.from(state.selected))) { MONTHS }
    LaunchedEffect(state.selected) {
        val page = pageOf(YearMonth.from(state.selected))
        if (page != pager.settledPage) pager.animateScrollToPage(page)
    }
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.collect { viewModel.showMonth(monthOf(it)) } }

    val shown = monthOf(pager.currentPage)
    TabList(contentPadding, state = list) {
        item(key = "title") {
            TabTitle(formats.monthTitle(shown, today)) {
                if (state.selected != today || shown != YearMonth.from(today)) TextAction("Today", { viewModel.select(today); scope.launch { pager.animateScrollToPage(pageOf(YearMonth.from(today))) } }, color = colors.signalText)
                RoundIconButton(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Previous month", { scope.launch { pager.animateScrollToPage(pager.targetPage - 1) } })
                RoundIconButton(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Next month", { scope.launch { pager.animateScrollToPage(pager.targetPage + 1) } })
            }
        }
        item(key = "month") {
            NudgeCard(Modifier.fillMaxWidth()) {
                WeekdayNames(formats, Modifier.padding(start = 10.dp, end = 10.dp, top = 14.dp, bottom = 4.dp))
                val height by remember(pager, formats.weekStart) {
                    derivedStateOf {
                        val offset = pager.currentPageOffsetFraction
                        val weeks = monthWeeks(monthOf(pager.currentPage), formats).size
                        val next = monthWeeks(monthOf(pager.currentPage + if (offset < 0) -1 else 1), formats).size
                        monthHeight(weeks + (next - weeks) * abs(offset))
                    }
                }
                HorizontalPager(pager, Modifier.padding(bottom = 8.dp).height(height), beyondViewportPageCount = 1, verticalAlignment = Alignment.Top) { page ->
                    MonthGrid(
                        monthOf(page), today, state.selected, formats, viewModel::select, Modifier.padding(horizontal = 10.dp),
                        marks = { state.marks[it] ?: DayMarks.None },
                    )
                }
            }
        }
        val items = state.days[state.selected].orEmpty()
        item(key = "day") {
            SectionHeader(formats.day(state.selected, today), Modifier.padding(top = 6.dp), items.size.takeIf { it > 0 }) {
                if (state.selected > today.plusDays(1)) {
                    Text(formats.countdown(state.selected, today), style = MaterialTheme.typography.bodySmall, color = colors.inkSecondary, modifier = Modifier.padding(end = 4.dp))
                }
                if (state.selected >= today) TextAction("Add", { addOn(state.selected) })
            }
        }
        if (items.isEmpty()) {
            item(key = "nothing") {
                NudgeCard(Modifier.fillMaxWidth().animateItem()) {
                    val isPast = state.selected < today
                    EmptyState(Scene.CALENDAR, if (isPast) "Nothing happened here" else "Nothing planned", if (isPast) "No tasks were due or finished on this day." else "This day is still free.")
                }
            }
        }
        items(items, key = { it.key }) { item -> TaskCard(item, state.categories[item.task.categoryId], today, actions, Modifier.animateItem()) }
        if (state.deadlines.isNotEmpty()) {
            item(key = "deadlines") { Deadlines(state.deadlines, state, today, formats, openTask) }
        }
    }

    later?.let { item ->
        LaterSheet(
            item.task, state.now, state.snoozeMinutes,
            LaterActions({ viewModel.tasks.snooze(item.task, it) }, { viewModel.tasks.postpone(item.task, it) }, { viewModel.tasks.skip(item.task) }),
            onDismiss = { later = null },
        )
    }
}

/** One-off tasks on the horizon, with how much time is left. */
@Composable
private fun Deadlines(items: List<AgendaItem>, state: CalendarState, today: LocalDate, formats: Formats, openTask: (Long) -> Unit) {
    val colors = NudgeTheme.colors
    Column {
        SectionHeader("Upcoming deadlines", Modifier.padding(top = 6.dp))
        NudgeCard(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            items.forEachIndexed { index, item ->
                if (index > 0) Hairline(inset = 36.dp)
                Row(
                    Modifier.fillMaxWidth().clickable(role = Role.Button) { openTask(item.task.id) }.heightIn(min = 56.dp).padding(horizontal = 18.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    val category = state.categories[item.task.categoryId]
                    Dot(category?.let { NudgeTheme.tone(it.color).fill } ?: colors.inkFaint)
                    Column(Modifier.weight(1f)) {
                        Text(item.task.title, style = MaterialTheme.typography.bodyLarge.medium(), color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(formats.slot(item.slot, today), style = MaterialTheme.typography.bodySmall, color = colors.inkSecondary)
                    }
                    // A week or less deserves attention.
                    val isClose = ChronoUnit.DAYS.between(today, item.slot.date) <= 7
                    Text(formats.countdown(item.slot.date, today), style = MaterialTheme.typography.bodySmall.medium(), color = if (isClose) colors.signalText else colors.inkSecondary)
                }
            }
        }
    }
}
