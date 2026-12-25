package com.nudge.app.ui.alert

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.nudge.app.MainActivity
import com.nudge.app.domain.model.Slot
import com.nudge.app.domain.model.Task
import com.nudge.app.ui.NudgeWindow
import com.nudge.app.ui.common.LocalFormats
import com.nudge.app.ui.components.ButtonKind
import com.nudge.app.ui.components.NudgeButton
import com.nudge.app.ui.components.NudgeSheet
import com.nudge.app.ui.components.SheetRow
import com.nudge.app.ui.container
import com.nudge.app.ui.tasks.LaterActions
import com.nudge.app.ui.tasks.LaterOptions
import kotlinx.coroutines.launch

/** "More" on a notification: all the ways to answer it, on top of whatever the user is doing. */
class ReminderOptionsActivity : ComponentActivity() {

    private var taskId by mutableLongStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        taskId = intent.taskId()
        setContent {
            NudgeWindow(container) { settings ->
                var task by remember { mutableStateOf<Task?>(null) }
                LaunchedEffect(taskId) {
                    // Answered elsewhere in the meantime: nothing left to decide.
                    task = container.tasks.find(taskId)?.takeIf { it.due != null }
                    if (task == null) finish()
                }
                val shown = task ?: return@NudgeWindow
                val formats = LocalFormats.current
                val now = container.clock.local()
                NudgeSheet(::finish, title = shown.title, subtitle = shown.due?.let { "Due " + formats.slotInSentence(it, now.toLocalDate()) }) { sheet ->
                    fun answer(confirmation: String?, action: suspend () -> Unit) = sheet.close { finish(confirmation, action) }
                    SheetRow(Modifier.padding(bottom = 12.dp)) {
                        NudgeButton("Done", { answer(null) { container.taskActions.complete(shown.id) } }, Modifier.weight(1f), icon = Icons.Rounded.Check)
                        NudgeButton("Open", { sheet.close { open(shown.id); finish() } }, Modifier.weight(1f), kind = ButtonKind.SECONDARY, icon = Icons.Rounded.OpenInFull)
                    }
                    LaterOptions(
                        shown, now, settings.snoozeMinutes,
                        LaterActions(
                            onSnooze = { minutes -> answer("Snoozed for ${formats.duration(minutes)}") { container.taskActions.snooze(shown.id, minutes) } },
                            onPostpone = { slot: Slot -> answer("Moved to " + formats.slotInSentence(slot, now.toLocalDate())) { container.taskActions.postpone(shown.id, slot) } },
                            onSkip = { answer("Skipped") { container.taskActions.skip(shown.id) } },
                        ),
                    )
                }
            }
        }
    }

    private fun finish(confirmation: String?, action: suspend () -> Unit) {
        container.scope.launch { action() }
        if (confirmation != null) Toast.makeText(applicationContext, confirmation, Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun open(id: Long) = startActivity(Intent(Intent.ACTION_VIEW, "nudge://task/$id".toUri(), this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        taskId = intent.taskId()
    }

    private fun Intent.taskId() = data?.lastPathSegment?.toLongOrNull() ?: 0
}
