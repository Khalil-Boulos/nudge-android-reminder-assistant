package com.nudge.app.ui.shell

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.nudge.app.domain.habit.HabitDraft
import com.nudge.app.domain.task.TaskDraft
import com.nudge.app.platform.isDayFirst
import com.nudge.app.ui.calendar.CalendarScreen
import com.nudge.app.ui.calendar.CalendarViewModel
import com.nudge.app.ui.capture.CaptureSheet
import com.nudge.app.ui.capture.CaptureViewModel
import com.nudge.app.ui.capture.canUseVoice
import com.nudge.app.ui.common.BackPreview
import com.nudge.app.ui.common.LocalContainer
import com.nudge.app.ui.common.containerViewModel
import com.nudge.app.ui.common.liftOff
import com.nudge.app.ui.common.page
import com.nudge.app.ui.common.rememberReminderHealth
import com.nudge.app.ui.components.AddButton
import com.nudge.app.ui.components.MaxContentWidth
import com.nudge.app.ui.components.ScreenPadding
import com.nudge.app.ui.habits.HabitDetailScreen
import com.nudge.app.ui.habits.HabitDetailViewModel
import com.nudge.app.ui.habits.HabitEditorScreen
import com.nudge.app.ui.habits.HabitEditorViewModel
import com.nudge.app.ui.habits.HabitsScreen
import com.nudge.app.ui.habits.HabitsViewModel
import com.nudge.app.ui.home.HomeNavigation
import com.nudge.app.ui.home.HomeScreen
import com.nudge.app.ui.home.HomeViewModel
import com.nudge.app.ui.settings.BackupRoute
import com.nudge.app.ui.settings.ReminderHealthRoute
import com.nudge.app.ui.settings.SettingsScreen
import com.nudge.app.ui.settings.SettingsViewModel
import com.nudge.app.ui.settings.settingsPages
import com.nudge.app.ui.tasks.TaskDetailScreen
import com.nudge.app.ui.tasks.TaskDetailViewModel
import com.nudge.app.ui.tasks.TaskEditorScreen
import com.nudge.app.ui.tasks.TaskEditorViewModel
import com.nudge.app.ui.tasks.TasksScreen
import com.nudge.app.ui.tasks.TasksViewModel
import com.nudge.app.ui.theme.NudgeTheme
import java.time.LocalDate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException

/** The app itself: five tabs, the screens above them, and quick capture within reach of all of them. */
@Composable
fun AppShell(destinations: Destinations, nav: NavHostController = rememberNavController()) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // The tabs live as long as the shell, so other screens can prepare one before switching to it.
    val home = containerViewModel { HomeViewModel(it) }
    val tasks = containerViewModel { TasksViewModel(it) }
    val habits = containerViewModel { HabitsViewModel(it) }
    val calendar = containerViewModel { CalendarViewModel(it) }
    val settings = containerViewModel { SettingsViewModel(it) }
    val captureModel = containerViewModel { CaptureViewModel(it, isDayFirst(context), createSavedStateHandle()) }
    val health by rememberReminderHealth()
    ShowMissedReminders(health?.notificationsAllowed)
    val hasOverdue by remember(home) { home.state.map { it != null && it.summary.overdue > 0 }.distinctUntilChanged() }.collectAsStateWithLifecycle(false)
    val attention = buildMap {
        if (hasOverdue) put(Tab.TASKS, "Something is overdue")
        if (health?.hasProblem == true) put(Tab.SETTINGS, "Reminders may not reach you")
    }
    val lists = Tab.entries.associateWith { tab -> rememberSaveable(tab.name, saver = LazyListState.Saver) { LazyListState() } }

    var isCapturing by rememberSaveable { mutableStateOf(false) }
    var startsWithVoice by rememberSaveable { mutableStateOf(false) }
    fun capture(text: String = "", date: LocalDate? = null, byVoice: Boolean = false) {
        captureModel.start(text, date)
        startsWithVoice = byVoice
        isCapturing = true
    }

    val entry by nav.currentBackStackEntryAsState()
    // Saved, because navigation is only ready after the first frame and the bar should be in place by then.
    var lastTab by rememberSaveable { mutableStateOf(Tab.HOME) }
    var isOnTab by rememberSaveable { mutableStateOf(true) }
    entry?.destination?.let { destination ->
        val tab = Tab.entries.firstOrNull { destination.hasRoute(it.route::class) }
        isOnTab = tab != null
        // Keeps showing the last tab while the bar slides away.
        if (tab != null) lastTab = tab
    }
    val current = lastTab.takeIf { isOnTab }
    fun select(tab: Tab) {
        if (tab == current) scope.launch { lists.getValue(tab).animateScrollToItem(0) } else nav.toTab(tab)
    }

    fun open(destination: Destination) {
        when (destination) {
            // Not `toTab`, which would bring back what was open above the dashboard.
            Destination.Home -> nav.popBackStack(HomeRoute, inclusive = false)
            is Destination.Task -> nav.navigate(TaskRoute(destination.id)) { launchSingleTop = true }
            is Destination.EditTask -> nav.navigate(TaskEditorRoute(destination.id))
            is Destination.NewTask -> nav.navigate(TaskEditorRoute(draft = destination.draft))
            is Destination.Habit -> nav.navigate(HabitRoute(destination.id)) { launchSingleTop = true }
            Destination.Backup -> nav.navigate(BackupRoute)
        }
    }
    LaunchedEffect(destinations) { destinations.flow.collect(::open) }

    BoxWithConstraints(Modifier.fillMaxSize().background(NudgeTheme.colors.background)) {
        val isWide = maxWidth >= 600.dp
        Row(Modifier.fillMaxSize()) {
            AnimatedVisibility(isWide && current != null, enter = expandHorizontally() + fadeIn(), exit = shrinkHorizontally() + fadeOut()) { SideBar(lastTab, attention, ::select) }
            Box(Modifier.weight(1f).fillMaxHeight()) {
                val insets = WindowInsets.safeDrawing.asPaddingValues()
                val bar = if (isWide) 0.dp else BottomBarHeight
                // Next to the side bar only the far edge can have a camera cutout.
                val sides = WindowInsets.safeDrawing.only(if (isWide) WindowInsetsSides.End else WindowInsetsSides.Horizontal)
                fun tabPadding(tab: Tab) = PaddingValues(
                    top = insets.calculateTopPadding(), bottom = insets.calculateBottomPadding() + bar + if (tab == Tab.HOME) QuickAddHeight else 0.dp,
                )
                NavHost(
                    nav, startDestination = HomeRoute,
                    enterTransition = { if (isBetweenTabs()) tabEnter else slideInHorizontally(slow()) { it / 6 } + fadeIn(slow()) },
                    exitTransition = { if (isBetweenTabs()) tabExit else slideOutHorizontally(slow()) { -it / 10 } + fadeOut(fast()) },
                    popEnterTransition = { if (isBetweenTabs()) tabEnter else slideInHorizontally(slow()) { -it / 10 } + fadeIn(slow()) },
                    popExitTransition = { if (isBetweenTabs()) tabExit else slideOutHorizontally(slow()) { it / 6 } + fadeOut(fast()) },
                    predictivePopEnterTransition = { if (isBetweenTabs()) tabEnter else EnterTransition.None },
                    predictivePopExitTransition = { edge -> if (isBetweenTabs()) tabExit else liftOff(edge) },
                ) {
                    tab<HomeRoute>(nav, sides) {
                        val state by home.state.collectAsStateWithLifecycle()
                        val navigation = remember(nav) {
                            HomeNavigation(
                                openTask = { nav.navigate(TaskRoute(it)) },
                                openTasks = { view -> tasks.show(view); nav.toTab(Tab.TASKS) },
                                openHabit = { nav.navigate(HabitRoute(it)) },
                                openHabits = { nav.toTab(Tab.HABITS) },
                                openDay = { date -> calendar.select(date); nav.toTab(Tab.CALENDAR) },
                                openHealth = { nav.navigate(ReminderHealthRoute) },
                                capture = { capture(it) },
                            )
                        }
                        HomeScreen(state, health, home, navigation, tabPadding(Tab.HOME), lists.getValue(Tab.HOME))
                    }
                    tab<TasksRoute>(nav, sides) {
                        val state by tasks.state.collectAsStateWithLifecycle()
                        val query by tasks.query.collectAsStateWithLifecycle()
                        TasksScreen(state, query, tasks, { nav.navigate(TaskRoute(it)) }, { capture() }, tabPadding(Tab.TASKS), lists.getValue(Tab.TASKS))
                    }
                    tab<HabitsRoute>(nav, sides) {
                        val state by habits.state.collectAsStateWithLifecycle()
                        HabitsScreen(
                            state, habits.interactions, { nav.navigate(HabitRoute(it)) }, { idea -> nav.navigate(HabitEditorRoute(draft = idea?.toJson())) },
                            tabPadding(Tab.HABITS), lists.getValue(Tab.HABITS),
                        )
                    }
                    tab<CalendarRoute>(nav, sides) {
                        val state by calendar.state.collectAsStateWithLifecycle()
                        CalendarScreen(state, calendar, { nav.navigate(TaskRoute(it)) }, { day -> capture(date = day) }, tabPadding(Tab.CALENDAR), lists.getValue(Tab.CALENDAR))
                    }
                    tab<SettingsRoute>(nav, sides) {
                        val state by settings.state.collectAsStateWithLifecycle()
                        SettingsScreen(state, health, { nav.navigate(it) }, tabPadding(Tab.SETTINGS), lists.getValue(Tab.SETTINGS))
                    }
                    details(nav)
                    settingsPages(nav, settings)
                }

                // Three-button navigation would otherwise sit in the middle of scrolling text. With gestures this has no height.
                Spacer(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().windowInsetsBottomHeight(WindowInsets.tappableElement)
                        .background(NudgeTheme.colors.background.copy(alpha = 0.94f)),
                )
                Column(Modifier.align(Alignment.BottomCenter), horizontalAlignment = Alignment.CenterHorizontally) {
                    // One host for all screens, so a confirmation survives the screen it came from.
                    Snackbars()
                    val clearance by animateDpAsState(if (current == null) insets.calculateBottomPadding() else 0.dp, label = "clearance")
                    Spacer(Modifier.height(clearance))
                    AnimatedVisibility(
                        current != null,
                        enter = expandVertically(slow(), expandFrom = Alignment.Top) + fadeIn(slow()), exit = shrinkVertically(slow(), shrinkTowards = Alignment.Top) + fadeOut(fast()),
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            TabActions(lastTab, isWide) { byVoice ->
                                when (lastTab) {
                                    Tab.HABITS -> nav.navigate(HabitEditorRoute())
                                    Tab.CALENDAR -> capture(date = calendar.state.value?.let { state -> state.selected.takeIf { it >= state.now.toLocalDate() } })
                                    else -> capture(byVoice = byVoice)
                                }
                            }
                            if (!isWide) BottomBar(lastTab, attention, ::select)
                        }
                    }
                }
            }
        }
    }

    if (isCapturing) {
        val container = LocalContainer.current
        CaptureSheet(
            captureModel,
            onAdded = { id, text -> container.messages.show(text, "Edit") { destinations.open(Destination.EditTask(id)) } },
            onMore = { draft -> nav.navigate(TaskEditorRoute(draft = draft.toJson())) },
            onDismiss = { isCapturing = false },
            startWithVoice = startsWithVoice,
        )
    }
}

/** Reminders that came due while notifications were switched off appear as soon as they are allowed. */
@Composable
private fun ShowMissedReminders(isAllowed: Boolean?) {
    val container = LocalContainer.current
    var wasBlocked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(isAllowed) {
        if (isAllowed == true && wasBlocked) container.scope.launch { container.engine.sync() }
        wasBlocked = isAllowed == false
    }
}

/** What floats above the bar: the capture field on the dashboard, a round button elsewhere. */
@Composable
private fun TabActions(tab: Tab, isWide: Boolean, onAdd: (byVoice: Boolean) -> Unit) {
    val context = LocalContext.current
    val canSpeak = remember { canUseVoice(context) }
    val background = NudgeTheme.colors.background
    val safe = if (isWide) Modifier.windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)) else Modifier
    when (tab) {
        // Content fades out behind the field instead of running into it.
        Tab.HOME -> Box(
            Modifier.fillMaxWidth().background(Brush.verticalGradient(0f to background.copy(alpha = 0f), 0.55f to background, 1f to background)).then(safe).padding(horizontal = ScreenPadding).padding(top = 14.dp, bottom = 6.dp),
            contentAlignment = Alignment.Center,
        ) { QuickAddBar({ onAdd(false) }, if (canSpeak) ({ onAdd(true) }) else null, Modifier.widthIn(max = MaxContentWidth - ScreenPadding * 2)) }
        Tab.SETTINGS -> Unit
        else -> Box(Modifier.widthIn(max = MaxContentWidth).fillMaxWidth().then(safe).padding(end = ScreenPadding, bottom = 16.dp), contentAlignment = Alignment.CenterEnd) {
            AddButton(if (tab == Tab.HABITS) "New habit" else "Add a reminder", { onAdd(false) })
        }
    }
}

private fun NavGraphBuilder.details(nav: NavHostController) {
    page<TaskRoute>(nav) { entry ->
        val id = entry.toRoute<TaskRoute>().id
        // Opening another task on top replaces the arguments of this entry, hence the key.
        val viewModel = containerViewModel("task/$id") { TaskDetailViewModel(it, id) }
        val state by viewModel.state.collectAsStateWithLifecycle()
        TaskDetailScreen(state, viewModel, { nav.leave(entry) }, { nav.navigate(TaskEditorRoute(id)) }) { copy -> nav.navigate(TaskEditorRoute(draft = copy.toJson())) }
    }
    editor<TaskEditorRoute>(nav) { entry ->
        val route = entry.toRoute<TaskEditorRoute>()
        val viewModel = containerViewModel { TaskEditorViewModel(it, route.id.takeIf { id -> id != 0L }, readDraft(route.draft, TaskDraft::fromJson), createSavedStateHandle()) }
        val state by viewModel.state.collectAsStateWithLifecycle()
        TaskEditorScreen(state, viewModel) { nav.leave(entry) }
    }
    page<HabitRoute>(nav) { entry ->
        val id = entry.toRoute<HabitRoute>().id
        val viewModel = containerViewModel("habit/$id") { HabitDetailViewModel(it, id) }
        val state by viewModel.state.collectAsStateWithLifecycle()
        HabitDetailScreen(state, viewModel.interactions, { nav.leave(entry) }) { nav.navigate(HabitEditorRoute(id)) }
    }
    editor<HabitEditorRoute>(nav) { entry ->
        val route = entry.toRoute<HabitEditorRoute>()
        val viewModel = containerViewModel { HabitEditorViewModel(it, route.id.takeIf { id -> id != 0L }, readDraft(route.draft, HabitDraft::fromJson), createSavedStateHandle()) }
        val state by viewModel.state.collectAsStateWithLifecycle()
        HabitEditorScreen(state, viewModel) { nav.leave(entry) }
    }
}

/** Drafts can arrive from outside, so an unreadable one just means starting empty. */
private fun <T> readDraft(json: String?, read: (String) -> T): T? = try {
    json?.let(read)
} catch (_: SerializationException) {
    null
} catch (_: IllegalArgumentException) {
    null
}

/** Goes back once, even when tapped twice while the screen is already closing. */
private fun NavHostController.leave(from: NavBackStackEntry) {
    if (currentBackStackEntry == from) popBackStack()
}

private fun NavHostController.toTab(tab: Tab) = navigate(tab.route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

private inline fun <reified T : Any> NavGraphBuilder.tab(nav: NavHostController, sides: WindowInsets, noinline content: @Composable () -> Unit) =
    composable<T> { entry ->
        // Tabs replace each other in place. Only what lies above them is lifted off.
        BackPreview(nav, entry, isCard = { top -> !top.isTab() }) { Box(Modifier.windowInsetsPadding(sides)) { content() } }
    }

/** Editors come up from below: they are something to finish or put away, not a place to go to. */
private inline fun <reified T : Any> NavGraphBuilder.editor(nav: NavHostController, noinline content: @Composable AnimatedContentScope.(NavBackStackEntry) -> Unit) = page<T>(
    nav,
    enter = { slideInVertically(slow()) { it / 6 } + fadeIn(slow()) },
    popExit = { slideOutVertically(slow()) { it / 6 } + fadeOut(fast()) },
    content = content,
)

private fun NavBackStackEntry.isTab() = Tab.entries.any { destination.hasRoute(it.route::class) }
private fun AnimatedContentTransitionScope<NavBackStackEntry>.isBetweenTabs() = initialState.isTab() && targetState.isTab()

private fun <T> slow() = tween<T>(320, easing = FastOutSlowInEasing)
private fun <T> fast() = tween<T>(120)
private val tabEnter = fadeIn(tween(210, delayMillis = 70)) + scaleIn(tween(210, delayMillis = 70), initialScale = 0.985f)
private val tabExit = fadeOut(tween(70))
