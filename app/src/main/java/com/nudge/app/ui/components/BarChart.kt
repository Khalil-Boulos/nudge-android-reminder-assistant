package com.nudge.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nudge.app.ui.theme.NudgeTheme

/** [value] runs from 0 to 1; `null` means there was nothing to do. [readout] is what tapping the bar says. */
data class Bar(val label: String, val value: Float?, val readout: String)

/**
 * Completion over time. Every bar is a meter: the faint part is what was still open. Tapping one says its
 * value in words, so the exact numbers are there without printing one on every bar.
 */
@Composable
fun BarChart(bars: List<Bar>, color: Color, modifier: Modifier = Modifier, height: Dp = 92.dp, current: Int = bars.lastIndex) {
    val colors = NudgeTheme.colors
    var selected by rememberSaveable(current) { mutableIntStateOf(current) }
    var isShown by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { isShown = true }

    Column(modifier.fillMaxWidth()) {
        Text(bars.getOrNull(selected)?.readout.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = colors.inkSecondary, modifier = Modifier.clearAndSetSemantics { })
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            bars.forEachIndexed { index, bar ->
                val isSelected = index == selected
                Column(
                    Modifier.weight(1f)
                        .selectable(isSelected, remember { MutableInteractionSource() }, indication = null, role = Role.Tab) { selected = index }
                        .semantics { contentDescription = bar.readout },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    BarBody(if (isShown) bar.value else bar.value?.let { 0f }, color, isSelected || bars.size <= 7, height)
                    Text(
                        bar.label, maxLines = 1, softWrap = false, textAlign = TextAlign.Center, color = if (isSelected) colors.ink else colors.inkSecondary,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium),
                        modifier = Modifier.padding(top = 8.dp).wrapContentWidth(unbounded = true).clearAndSetSemantics { },
                    )
                }
            }
        }
    }
}

private val BarShape = RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)

@Composable
private fun BarBody(value: Float?, color: Color, isStrong: Boolean, height: Dp) {
    val colors = NudgeTheme.colors
    val share by animateFloatAsState((value ?: 0f).coerceIn(0f, 1f), spring(dampingRatio = 0.9f, stiffness = 120f), label = "bar")
    Box(Modifier.height(height).widthIn(max = 22.dp).fillMaxWidth(0.72f), contentAlignment = Alignment.BottomCenter) {
        if (value == null) {
            Box(Modifier.fillMaxWidth(0.5f).height(2.dp).background(colors.inkFaint))
        } else {
            Box(Modifier.fillMaxWidth().fillMaxHeight().clip(BarShape).background(colors.inset))
            Box(Modifier.fillMaxWidth().fillMaxHeight(share).clip(BarShape).background(if (isStrong) color else color.copy(alpha = 0.55f)))
        }
    }
}
