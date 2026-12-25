package com.nudge.app.ui.shell

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.nudge.app.ui.components.Dot
import com.nudge.app.ui.components.RoundIconButton
import com.nudge.app.ui.theme.NudgeTheme

val BottomBarHeight = 64.dp
val QuickAddHeight = 72.dp

/** @param attention what needs a look, per tab. Marked with a dot; the text is for screen readers. */
@Composable
fun BottomBar(current: Tab, attention: Map<Tab, String>, onSelect: (Tab) -> Unit, modifier: Modifier = Modifier) {
    val colors = NudgeTheme.colors
    Box(modifier.fillMaxWidth().background(colors.background).windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)), contentAlignment = Alignment.Center) {
        Row(Modifier.widthIn(max = 560.dp).fillMaxWidth().height(BottomBarHeight).padding(horizontal = 8.dp).selectableGroup()) {
            Tab.entries.forEach { tab -> TabItem(tab, tab == current, attention[tab], { onSelect(tab) }, Modifier.weight(1f).fillMaxHeight()) }
        }
    }
}

/** The same choices along the side, for tablets, unfolded phones and landscape. */
@Composable
fun SideBar(current: Tab, attention: Map<Tab, String>, onSelect: (Tab) -> Unit, modifier: Modifier = Modifier) {
    val sides = WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical)
    Column(
        modifier.fillMaxHeight().background(NudgeTheme.colors.background).windowInsetsPadding(sides).width(88.dp).selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Tab.entries.forEach { tab -> TabItem(tab, tab == current, attention[tab], { onSelect(tab) }, Modifier.fillMaxWidth().height(60.dp)) }
    }
}

@Composable
private fun TabItem(tab: Tab, isSelected: Boolean, attention: String?, onSelect: () -> Unit, modifier: Modifier) {
    val colors = NudgeTheme.colors
    val color by animateColorAsState(if (isSelected) colors.ink else colors.inkSecondary, label = "tab")
    val dot by animateFloatAsState(if (attention != null) 1f else 0f, spring(dampingRatio = 0.45f, stiffness = 500f), label = "dot")
    Column(
        modifier.selectable(isSelected, remember { MutableInteractionSource() }, ripple(bounded = false, radius = 36.dp), role = Role.Tab, onClick = onSelect),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Box(if (attention != null) Modifier.semantics { contentDescription = attention } else Modifier) {
            Icon(if (isSelected) tab.selectedIcon else tab.icon, contentDescription = null, tint = color, modifier = Modifier.size(25.dp))
            Dot(colors.signal, Modifier.align(Alignment.TopEnd).offset(x = 5.dp, y = (-2).dp).scale(dot.coerceAtLeast(0f)), size = 7.dp)
        }
        Text(
            tab.label, color = color, maxLines = 1, modifier = Modifier.padding(top = 3.dp),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium),
        )
    }
}

/** Always within reach on the dashboard: one tap to write, one tap to speak. */
@Composable
fun QuickAddBar(onType: () -> Unit, onSpeak: (() -> Unit)?, modifier: Modifier = Modifier) {
    val colors = NudgeTheme.colors
    val shadow = Shadow(radius = 24.dp, color = if (colors.isDark) colors.background.copy(alpha = 0.6f) else colors.cardShadow, offset = DpOffset(0.dp, 8.dp))
    Row(
        modifier.height(60.dp).fillMaxWidth().dropShadow(CircleShape, shadow).clip(CircleShape).background(colors.card).border(1.dp, colors.cardBorder, CircleShape)
            .clickable(onClickLabel = "Add a reminder", role = Role.Button, onClick = onType).padding(start = 22.dp, end = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Remind me to\u2026", style = MaterialTheme.typography.bodyLarge, color = colors.inkSecondary, maxLines = 1, modifier = Modifier.weight(1f))
        if (onSpeak != null) RoundIconButton(Icons.Rounded.Mic, "Speak a reminder", onSpeak)
        Box(Modifier.size(46.dp).clip(CircleShape).background(colors.signal), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Add, contentDescription = null, tint = colors.onSignal, modifier = Modifier.size(26.dp))
        }
    }
}
