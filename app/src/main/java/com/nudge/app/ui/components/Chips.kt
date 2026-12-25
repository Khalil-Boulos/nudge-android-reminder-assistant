package com.nudge.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nudge.app.ui.theme.NudgeTheme

/** One option out of several. Selected means inverted ink, so the state never depends on hue. */
@Composable
fun ChoiceChip(
    text: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    dot: Color? = null,
    count: Int? = null,
    /** For groups where any number can be on. */
    isToggle: Boolean = false,
) {
    val colors = NudgeTheme.colors
    val background by animateColorAsState(if (isSelected) colors.ink else colors.inset, label = "chip")
    val content by animateColorAsState(if (isSelected) MaterialTheme.colorScheme.onPrimary else colors.ink, label = "chip text")
    val action = if (isToggle) {
        Modifier.toggleable(isSelected, role = Role.Checkbox, onValueChange = { onClick() })
    } else {
        Modifier.selectable(isSelected, role = Role.RadioButton, onClick = onClick)
    }
    Row(
        modifier.clip(CircleShape).background(background).then(action).heightIn(min = 40.dp).padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dot != null) Dot(dot)
        if (icon != null) Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (count != null && count > 0) {
            Text(count.toString(), style = MaterialTheme.typography.labelLarge, color = if (isSelected) content.copy(alpha = 0.7f) else colors.inkSecondary)
        }
    }
}

/** A setting of the thing being created: shows its value, opens its picker, and can be cleared. */
@Composable
fun ValueChip(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isSet: Boolean = true,
    dot: Color? = null,
    /** Its choices are being shown. */
    isOpen: Boolean = false,
    onClear: (() -> Unit)? = null,
) {
    val colors = NudgeTheme.colors
    val content = if (isSet) colors.ink else colors.inkSecondary
    Row(
        modifier.clip(CircleShape).background(colors.inset).then(if (isOpen) Modifier.border(1.5.dp, colors.ink, CircleShape) else Modifier)
            .clickable(role = Role.Button, onClick = onClick).heightIn(min = 40.dp)
            .padding(start = 13.dp, end = if (onClear != null) 4.dp else 14.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dot != null) Dot(dot) else Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (onClear != null) {
            RoundIconButton(Icons.Rounded.Close, "Remove $text", onClear, size = 32.dp, iconSize = 16.dp, tint = colors.inkSecondary)
        }
    }
}

/** A handful of mutually exclusive options in one bar. */
@Composable
fun <T> SegmentedChoice(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val colors = NudgeTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Row(modifier.fillMaxWidth().clip(shape).background(colors.inset).padding(4.dp).selectableGroup()) {
        options.forEach { (value, label) ->
            val isSelected = value == selected
            val background by animateColorAsState(if (isSelected) colors.card else Color.Transparent, label = "segment")
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(background)
                    .selectable(isSelected, role = Role.RadioButton) { onSelect(value) }.heightIn(min = 40.dp).padding(horizontal = 4.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label, style = MaterialTheme.typography.labelLarge, color = if (isSelected) colors.ink else colors.inkSecondary,
                    textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
