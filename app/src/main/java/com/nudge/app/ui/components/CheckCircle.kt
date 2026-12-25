package com.nudge.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nudge.app.domain.model.Priority
import com.nudge.app.ui.theme.NudgeTheme

/**
 * The control that finishes a task. The ring gets heavier and warmer with priority; finishing fills it with
 * green and draws the tick.
 */
@Composable
fun CheckCircle(
    isChecked: Boolean,
    onToggle: () -> Unit,
    description: String,
    modifier: Modifier = Modifier,
    priority: Priority = Priority.MEDIUM,
    size: Dp = 24.dp,
    enabled: Boolean = true,
) {
    val colors = NudgeTheme.colors
    val haptics = LocalHapticFeedback.current
    val progress by animateFloatAsState(if (isChecked) 1f else 0f, spring(dampingRatio = 0.6f, stiffness = 380f), label = "check")
    val ring = when (priority) {
        Priority.LOW -> colors.inkFaint
        Priority.MEDIUM -> colors.inkSecondary
        Priority.HIGH, Priority.URGENT -> colors.signal
    }
    val width = if (priority == Priority.LOW) 1.6.dp else 2.dp
    val path = remember { Path() }
    val drawn = remember { Path() }
    val measure = remember { PathMeasure() }

    Box(
        modifier.size(48.dp).clip(CircleShape)
            .toggleable(isChecked, enabled, Role.Checkbox) {
                haptics.performHapticFeedback(if (isChecked) HapticFeedbackType.ToggleOff else HapticFeedbackType.Confirm)
                onToggle()
            }
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(size)) {
            val stroke = width.toPx()
            if (priority == Priority.URGENT) drawCircle(colors.signalSoft)
            drawCircle(ring, radius = (this.size.minDimension - stroke) / 2, style = Stroke(stroke), alpha = 1f - progress.coerceIn(0f, 1f))
            if (progress > 0.01f) {
                drawCircle(colors.done, radius = this.size.minDimension / 2 * progress)
                drawTick(colors.onDone, progress.coerceIn(0f, 1f), path, drawn, measure)
            }
        }
    }
}

/** Draws the first [progress] of a tick that fills the drawing area. */
internal fun DrawScope.drawTick(color: Color, progress: Float, path: Path, drawn: Path, measure: PathMeasure, stroke: Float = size.minDimension * 0.1f) {
    path.reset()
    path.moveTo(size.width * 0.29f, size.height * 0.52f)
    path.lineTo(size.width * 0.44f, size.height * 0.67f)
    path.lineTo(size.width * 0.72f, size.height * 0.36f)
    measure.setPath(path, false)
    drawn.reset()
    measure.getSegment(0f, measure.length * ((progress - 0.35f) / 0.65f).coerceIn(0f, 1f), drawn, true)
    drawPath(drawn, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** A finished, skipped or missed occurrence: same size as [CheckCircle], but only a sign. */
@Composable
fun StateMark(color: Color, onColor: Color, kind: MarkKind, modifier: Modifier = Modifier, size: Dp = 24.dp) {
    val path = remember { Path() }
    val drawn = remember { Path() }
    val measure = remember { PathMeasure() }
    Box(modifier.size(48.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            drawCircle(color)
            val w = this.size.width
            val stroke = w * 0.1f
            when (kind) {
                MarkKind.TICK -> drawTick(onColor, 1f, path, drawn, measure)
                MarkKind.DASH -> drawLine(onColor, Offset(w * 0.32f, w * 0.5f), Offset(w * 0.68f, w * 0.5f), stroke, StrokeCap.Round)
                MarkKind.CROSS -> {
                    drawLine(onColor, Offset(w * 0.35f, w * 0.35f), Offset(w * 0.65f, w * 0.65f), stroke, StrokeCap.Round)
                    drawLine(onColor, Offset(w * 0.65f, w * 0.35f), Offset(w * 0.35f, w * 0.65f), stroke, StrokeCap.Round)
                }
            }
        }
    }
}

enum class MarkKind { TICK, DASH, CROSS }
