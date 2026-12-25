package com.nudge.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

class SwipeAction(val label: String, val icon: ImageVector, val color: Color, val onColor: Color, val onTrigger: () -> Unit)

/**
 * Swipe towards the end for [toEnd], towards the start for [toStart]. The row always springs back: what
 * happens to it is decided by the data, not by the gesture. Screen readers get the same actions as a menu.
 */
@Composable
fun SwipeActions(toEnd: SwipeAction?, toStart: SwipeAction?, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val threshold = with(LocalDensity.current) { 88.dp.toPx() }
    var isArmed by remember { mutableStateOf(false) }

    val dragState = rememberDraggableState { delta ->
        val current = offset.value
        // Past the threshold the row gets heavier, so it feels like it has arrived.
        val resistance = if (abs(current) > threshold && current * delta > 0) 0.35f else 1f
        val next = (current + delta * resistance).coerceIn(if (toStart != null) -threshold * 2 else 0f, if (toEnd != null) threshold * 2 else 0f)
        scope.launch { offset.snapTo(next) }
        val armed = abs(next) >= threshold
        if (armed != isArmed) {
            isArmed = armed
            haptics.performHapticFeedback(if (armed) HapticFeedbackType.GestureThresholdActivate else HapticFeedbackType.SegmentFrequentTick)
        }
    }

    Box(
        modifier.clipToBounds().semantics {
            customActions = listOfNotNull(toEnd, toStart).map { CustomAccessibilityAction(it.label) { it.onTrigger(); true } }
        },
    ) {
        val action = if (offset.value > 0) toEnd else toStart
        if (action != null && offset.value != 0f) {
            Box(Modifier.matchParentSize().background(action.color)) {
                Row(
                    Modifier.align(if (offset.value > 0) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 24.dp).graphicsLayer {
                        val reveal = (abs(offset.value) / threshold).coerceIn(0f, 1f)
                        alpha = reveal
                        scaleX = 0.7f + 0.3f * reveal
                        scaleY = scaleX
                    },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(action.icon, contentDescription = null, tint = action.onColor, modifier = Modifier.size(22.dp))
                    Text(action.label, style = MaterialTheme.typography.labelLarge, color = action.onColor, modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
        Box(
            Modifier
                .offset { IntOffset(offset.value.roundToInt(), 0) }
                .draggable(
                    state = dragState,
                    orientation = Orientation.Horizontal,
                    enabled = toEnd != null || toStart != null,
                    reverseDirection = LocalLayoutDirection.current == LayoutDirection.Rtl,
                    onDragStopped = {
                        val triggered = if (isArmed) (if (offset.value > 0) toEnd else toStart) else null
                        isArmed = false
                        offset.animateTo(0f, spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow))
                        triggered?.onTrigger?.invoke()
                    },
                ),
        ) { content() }
    }
}
