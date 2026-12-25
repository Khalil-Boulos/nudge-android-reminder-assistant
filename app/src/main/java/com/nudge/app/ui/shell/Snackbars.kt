package com.nudge.app.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nudge.app.ui.common.LocalContainer
import com.nudge.app.ui.components.TextAction
import com.nudge.app.ui.theme.NudgeTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** Shows what just happened, with a way back. A newer message replaces the one before it. */
@Composable
fun Snackbars(modifier: Modifier = Modifier) {
    val container = LocalContainer.current
    val host = remember { SnackbarHostState() }
    LaunchedEffect(container) {
        container.messages.flow.collectLatest { message ->
            val result = host.showSnackbar(message.text, message.actionLabel, duration = if (message.actionLabel == null) SnackbarDuration.Short else SnackbarDuration.Long)
            val action = message.onAction
            if (result == SnackbarResult.ActionPerformed && action != null) container.scope.launch(Dispatchers.Main) { action() }
        }
    }
    SnackbarHost(host, modifier) { data ->
        val colors = NudgeTheme.colors
        val background = if (colors.isDark) colors.inset else colors.hero
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp).widthIn(max = 520.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(background)
                .heightIn(min = 52.dp).padding(start = 18.dp, end = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(data.visuals.message, style = MaterialTheme.typography.bodyMedium, color = colors.onHero, modifier = Modifier.weight(1f).padding(vertical = 12.dp))
            data.visuals.actionLabel?.let { label -> TextAction(label, data::performAction, color = colors.heroSignal) }
        }
    }
}
