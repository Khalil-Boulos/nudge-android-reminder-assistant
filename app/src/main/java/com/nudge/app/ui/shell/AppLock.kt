package com.nudge.app.ui.shell

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import com.nudge.app.ui.components.NudgeButton
import com.nudge.app.ui.components.Scene
import com.nudge.app.ui.components.SceneArt
import com.nudge.app.ui.theme.NudgeTheme

/** Whether the user has shown who they are. Holds until the app has been out of sight for a while. */
class LockState : ViewModel() {
    var isOpen by mutableStateOf(false)
        private set
    private var leftAt: Long? = null

    fun open() {
        isOpen = true
    }

    fun leave() {
        leftAt = SystemClock.elapsedRealtime()
    }

    /** Coming straight back, for example from a file picker or after turning the phone, does not count as leaving. */
    fun comeBack() {
        val left = leftAt ?: return
        if (SystemClock.elapsedRealtime() - left > GRACE_MILLIS) isOpen = false
        leftAt = null
    }

    private companion object {
        const val GRACE_MILLIS = 30_000L
    }
}

@Composable
fun LockScreen(unlock: () -> Unit) {
    val colors = NudgeTheme.colors
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(Unit) { lifecycle.withResumed { unlock() } }
    Column(
        Modifier.fillMaxSize().background(colors.background).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        SceneArt(Scene.NUDGE)
        Text("Nudge is locked", style = MaterialTheme.typography.headlineSmall, color = colors.ink, modifier = Modifier.padding(top = 24.dp, bottom = 20.dp))
        NudgeButton("Unlock", unlock, icon = Icons.Rounded.LockOpen)
    }
}
