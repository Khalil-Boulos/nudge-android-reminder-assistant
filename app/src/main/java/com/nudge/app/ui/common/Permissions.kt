package com.nudge.app.ui.common

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.nudge.app.platform.SystemScreens

/**
 * Asks whether Nudge may send notifications. Once the user has said no twice Android stops showing the question,
 * and the only way left leads through the system settings.
 */
@Composable
fun rememberNotificationRequest(onAnswer: (Boolean) -> Unit = {}): () -> Unit {
    val context = LocalContext.current
    val askedAt = remember { longArrayOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
        // Nobody answers this fast: the question was never shown.
        val wasShown = SystemClock.elapsedRealtime() - askedAt[0] > 400
        if (!isGranted && !wasShown) SystemScreens.notifications(context)
        onAnswer(isGranted)
    }
    return {
        val isMissing = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (isMissing) {
            askedAt[0] = SystemClock.elapsedRealtime()
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            SystemScreens.notifications(context)
        }
    }
}
