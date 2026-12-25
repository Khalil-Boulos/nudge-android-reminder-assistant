package com.nudge.app.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.nudge.app.di.AppContainer
import com.nudge.app.domain.AppClock
import com.nudge.app.domain.format.Formats
import com.nudge.app.platform.ReminderHealth
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.time.Instant

val LocalContainer = staticCompositionLocalOf<AppContainer> { error("No container") }

/** How dates and times are written here; follows the phone and the user's week start. */
val LocalFormats = staticCompositionLocalOf { Formats() }

/** A view model that is built from the container, scoped to the current screen. */
@Composable
inline fun <reified VM : ViewModel> containerViewModel(key: String? = null, crossinline create: CreationExtras.(AppContainer) -> VM): VM {
    val container = LocalContainer.current
    return viewModel(key = key, factory = viewModelFactory { initializer { create(container) } })
}

/** The current moment, refreshed on every full minute for as long as someone is looking. */
fun AppClock.minutes(): Flow<Instant> = flow {
    while (true) {
        val now = now()
        emit(now)
        delay(60_000 - now.toEpochMilli() % 60_000 + 20)
    }
}

/** Runs [block] now and whenever the user comes back, e.g. from the system settings. */
@Composable
fun OnResume(block: () -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) block() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
}

/** Whether reminders can get through, re-checked every time the app comes to the front. */
@Composable
fun rememberReminderHealth(): State<ReminderHealth?> {
    val context = LocalContext.current
    val state = remember { mutableStateOf<ReminderHealth?>(null) }
    OnResume { state.value = ReminderHealth.check(context) }
    return state
}

/** Remembers a value the first time it becomes non-null, so closing animations keep their content. */
@Composable
fun <T : Any> rememberLast(value: T?): T? {
    var last by remember { mutableStateOf(value) }
    if (value != null) last = value
    return last
}
