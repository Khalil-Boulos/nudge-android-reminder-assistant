package com.nudge.app.ui.shell

import android.content.Intent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.serialization.Serializable

@Serializable data object HomeRoute
@Serializable data object TasksRoute
@Serializable data object HabitsRoute
@Serializable data object CalendarRoute
@Serializable data object SettingsRoute

@Serializable data class TaskRoute(val id: Long)
/** [id] 0 means a new task. [draft] is a `TaskDraft` as JSON to start from. */
@Serializable data class TaskEditorRoute(val id: Long = 0, val draft: String? = null)
@Serializable data class HabitRoute(val id: Long)
@Serializable data class HabitEditorRoute(val id: Long = 0, val draft: String? = null)

enum class Tab(val label: String, val route: Any, val icon: ImageVector, val selectedIcon: ImageVector) {
    HOME("Home", HomeRoute, Icons.Outlined.Home, Icons.Rounded.Home),
    TASKS("Tasks", TasksRoute, Icons.Outlined.CheckCircle, Icons.Rounded.CheckCircle),
    HABITS("Habits", HabitsRoute, Icons.Outlined.LocalFireDepartment, Icons.Rounded.LocalFireDepartment),
    CALENDAR("Calendar", CalendarRoute, Icons.Outlined.CalendarMonth, Icons.Rounded.CalendarMonth),
    SETTINGS("Settings", SettingsRoute, Icons.Outlined.Settings, Icons.Rounded.Settings),
}

/** A place in the app that something outside the current screen asks for. */
sealed interface Destination {
    data object Home : Destination
    data class Task(val id: Long) : Destination
    data class EditTask(val id: Long) : Destination
    data class NewTask(val draft: String) : Destination
    data class Habit(val id: Long) : Destination
    data object Backup : Destination

    companion object {
        const val EXTRA_DRAFT = "draft"

        /** Reads the links that notifications and other windows of the app open. */
        fun of(intent: Intent): Destination? {
            val uri = intent.data?.takeIf { it.scheme == "nudge" } ?: return null
            val id = uri.lastPathSegment?.toLongOrNull()
            return when (uri.host) {
                "home" -> Home
                "task" -> id?.let(::Task)
                "habit" -> id?.let(::Habit)
                "new" -> intent.getStringExtra(EXTRA_DRAFT)?.let(::NewTask)
                else -> null
            }
        }
    }
}

/** Passes on where to go next until the shell is there to take the user. */
class Destinations : ViewModel() {
    private val channel = Channel<Destination>(Channel.BUFFERED)
    val flow = channel.receiveAsFlow()

    fun open(destination: Destination) {
        channel.trySend(destination)
    }
}
