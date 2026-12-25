package com.nudge.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/** A meter bent into a circle. The nudge dot rides at the tip and rolls into place whenever progress changes. */
@Composable
fun ProgressRing(
    progress: Float,
    color: Color,
    track: Color,
    tip: Color,
    modifier: Modifier = Modifier,
    size: Dp = 116.dp,
    stroke: Dp = 10.dp,
    content: @Composable BoxScope.() -> Unit = {},
) {
    // Starts empty the first time it is shown, then remembers across rotation and navigation.
    var isShown by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { isShown = true }
    val animated by animateFloatAsState(
        if (isShown) progress.coerceIn(0f, 1f) else 0f,
        spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessVeryLow), label = "ring",
    )
    val ringColor by animateColorAsState(color, label = "ring colour")
    val tipColor by animateColorAsState(tip, label = "tip colour")

    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val width = stroke.toPx()
            val dot = width * 0.82f
            val radius = this.size.minDimension / 2 - dot
            drawCircle(track, radius, style = Stroke(width))
            val sweep = 360f * animated
            if (sweep > 0.5f) {
                drawArc(
                    ringColor, startAngle = -90f, sweepAngle = sweep, useCenter = false,
                    topLeft = Offset(center.x - radius, center.y - radius), size = Size(radius * 2, radius * 2),
                    style = Stroke(width, cap = StrokeCap.Round),
                )
            }
            val angle = Math.toRadians(sweep - 90.0)
            val tipAt = Offset(center.x + radius * cos(angle).toFloat(), center.y + radius * sin(angle).toFloat())
            drawCircle(tipColor, dot, tipAt)
        }
        content()
    }
}
