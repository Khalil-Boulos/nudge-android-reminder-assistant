package com.nudge.app.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import com.nudge.app.ui.common.page
import com.nudge.app.ui.components.DetailScaffold
import kotlinx.serialization.Serializable

@Serializable data object ReminderHealthRoute
@Serializable data object NewRemindersRoute
@Serializable data object FollowUpsRoute
@Serializable data object AlertsRoute
@Serializable data object SummariesRoute
@Serializable data object AppearanceRoute
@Serializable data object CategoriesRoute
@Serializable data object QuickCaptureRoute
@Serializable data object BackupRoute
@Serializable data object PrivacyRoute
@Serializable data object AboutRoute

fun NavGraphBuilder.settingsPages(nav: NavHostController, viewModel: SettingsViewModel) {
    page<NewRemindersRoute>(nav, viewModel) { state, back -> NewRemindersPage(state, viewModel, back) }
    page<FollowUpsRoute>(nav, viewModel) { state, back -> FollowUpsPage(state.settings, viewModel, back) }
    page<AlertsRoute>(nav, viewModel) { state, back -> AlertsPage(state.settings, viewModel, back) }
    page<SummariesRoute>(nav, viewModel) { state, back -> SummariesPage(state.settings, viewModel, back) }
    page<AppearanceRoute>(nav, viewModel) { state, back -> AppearancePage(state.settings, viewModel, back) }
    page<CategoriesRoute>(nav, viewModel) { state, back -> CategoriesPage(state.categories, viewModel, back) }
    page<BackupRoute>(nav, viewModel) { state, back -> BackupPage(state.settings, viewModel, back) }
    page<PrivacyRoute>(nav, viewModel) { state, back -> PrivacyPage(state.settings, viewModel, back) }
    page<ReminderHealthRoute>(nav, viewModel) { _, back -> ReminderHealthPage(viewModel::sendTestReminder, back) }
    page<QuickCaptureRoute>(nav, viewModel) { _, back -> QuickCapturePage(back) }
    page<AboutRoute>(nav, viewModel) { _, back -> AboutPage(back) }
}

private inline fun <reified T : Any> NavGraphBuilder.page(
    nav: NavHostController, viewModel: SettingsViewModel, noinline content: @Composable (SettingsState, () -> Unit) -> Unit,
) = page<T>(nav) { entry ->
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Going back twice in a row must not leave the settings altogether.
    val back = { if (nav.currentBackStackEntry == entry) nav.popBackStack() }
    val loaded = state
    if (loaded == null) DetailScaffold({ back() }) { } else content(loaded) { back() }
}
