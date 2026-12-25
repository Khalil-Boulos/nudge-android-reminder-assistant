package com.nudge.app.ui.alert

import android.app.KeyguardManager
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.nudge.app.domain.model.Priority
import com.nudge.app.domain.model.TaskWithSubtasks
import com.nudge.app.domain.reminder.AlertPlanner
import com.nudge.app.ui.NudgeWindow
import com.nudge.app.ui.common.minutes
import com.nudge.app.ui.common.rememberLast
import com.nudge.app.ui.container
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.time.LocalDateTime

/** Everything the alert screen shows about the reminder in front of the user. */
data class AlertState(val current: TaskWithSubtasks?, val waiting: Int, val snoozeMinutes: Int, val hidesDetails: Boolean, val now: LocalDateTime)

/** An urgent reminder on a locked phone: fills the screen until it has been answered, then makes way for the next one. */
class AlertActivity : ComponentActivity() {

    private var firstId by mutableLongStateOf(0)
    private var rings by mutableIntStateOf(0)
    private var silenced by mutableStateOf(emptySet<Long>())
    private var currentId: Long? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION") // The attributes in the manifest that replace these only work from Android 8.1 on.
        window.addFlags(
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
        )
        firstId = intent.taskId()
        setContent {
            NudgeWindow(container) {
                var state by remember { mutableStateOf<AlertState?>(null) }
                LaunchedEffect(firstId, silenced) { states().collect { state = it } }
                // An unanswered alarm must not keep the screen on all night.
                LaunchedEffect(rings) {
                    delay(SCREEN_ON_MILLIS)
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                val shown = state ?: return@NudgeWindow
                currentId = shown.current?.task?.id
                LaunchedEffect(shown.current == null) { if (shown.current == null) finish() }
                val task = rememberLast(shown.current) ?: return@NudgeWindow
                AlertScreen(
                    task, shown,
                    onDone = { container.scope.launch { container.taskActions.complete(task.task.id) } },
                    onSnooze = { minutes -> container.scope.launch { container.taskActions.snooze(task.task.id, minutes) } },
                    onSilence = { silence(task.task.id) },
                    onUnlock = { getSystemService(KeyguardManager::class.java).requestDismissKeyguard(this, null) },
                )
            }
        }
    }

    private fun states() = combine(container.tasks.activeTasks, container.settings.settings, container.clock.minutes()) { tasks, settings, _ ->
        val zone = container.clock.zone()
        val waiting = tasks.filter { it.task.priority == Priority.URGENT && it.task.id !in silenced && AlertPlanner.isWaiting(it.task, settings.alertPolicy, zone) }
        AlertState(
            current = waiting.firstOrNull { it.task.id == firstId } ?: waiting.minByOrNull { it.task.alert.lastAlertAt ?: container.clock.now() },
            waiting = waiting.size,
            snoozeMinutes = settings.snoozeMinutes,
            hidesDetails = settings.hideOnLockScreen && getSystemService(KeyguardManager::class.java).isKeyguardLocked,
            now = container.clock.local(),
        )
    }

    private fun silence(id: Long) {
        silenced = silenced + id
        container.scope.launch { container.taskActions.silence(id) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        firstId = intent.taskId()
        silenced = silenced - firstId
        rings++
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    /** Like on an alarm clock, the volume keys stop the noise. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val id = currentId
        if (id == null || (keyCode != KeyEvent.KEYCODE_VOLUME_DOWN && keyCode != KeyEvent.KEYCODE_VOLUME_UP)) return super.onKeyDown(keyCode, event)
        if (event.repeatCount == 0) container.scope.launch { container.taskActions.silence(id) }
        return true
    }

    private fun Intent.taskId() = data?.lastPathSegment?.toLongOrNull() ?: 0

    private companion object {
        const val SCREEN_ON_MILLIS = 120_000L
    }
}
