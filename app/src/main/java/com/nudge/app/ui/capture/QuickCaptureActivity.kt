package com.nudge.app.ui.capture

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.nudge.app.MainActivity
import com.nudge.app.domain.task.TaskDraft
import com.nudge.app.platform.isDayFirst
import com.nudge.app.ui.NudgeWindow
import com.nudge.app.ui.container
import com.nudge.app.ui.shell.Destination

/** Quick capture on top of whatever the user is doing: from the app icon, Quick Settings, sharing or selected text. */
class QuickCaptureActivity : ComponentActivity() {

    private val viewModel by viewModels<CaptureViewModel> {
        viewModelFactory { initializer { CaptureViewModel(container, isDayFirst(this@QuickCaptureActivity), createSavedStateHandle()) } }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) begin(intent)
        setContent {
            NudgeWindow(container) {
                CaptureSheet(viewModel, ::confirm, ::openEditor, ::finish, startWithVoice = intent.getBooleanExtra(EXTRA_VOICE, false))
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        begin(intent)
    }

    private fun begin(intent: Intent) {
        val text = when (intent.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_PROCESS_TEXT -> intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
            else -> null
        }
        if (text.isNullOrBlank()) viewModel.start() else viewModel.startWithShared(text, intent.getStringExtra(Intent.EXTRA_SUBJECT))
    }

    /** The app itself is not open, so there is no snackbar to use. */
    private fun confirm(id: Long, text: String) {
        val context = applicationContext
        ContextCompat.getMainExecutor(context).execute { Toast.makeText(context, text, Toast.LENGTH_LONG).show() }
    }

    private fun openEditor(draft: TaskDraft) = startActivity(
        Intent(Intent.ACTION_VIEW, "nudge://new".toUri(), this, MainActivity::class.java)
            .putExtra(Destination.EXTRA_DRAFT, draft.toJson()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )

    companion object {
        const val EXTRA_VOICE = "com.nudge.app.extra.VOICE"
    }
}
