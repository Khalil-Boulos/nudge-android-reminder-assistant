package com.nudge.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nudge.app.domain.model.CategoryColor
import com.nudge.app.ui.theme.NudgeTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorChoice(selected: CategoryColor, onSelect: (CategoryColor) -> Unit, modifier: Modifier = Modifier) {
    val colors = NudgeTheme.colors
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, maxItemsInEachRow = 5) {
        CategoryColor.entries.forEach { color ->
            val isSelected = color == selected
            Box(
                Modifier.size(52.dp).clip(CircleShape).selectable(isSelected, role = Role.RadioButton) { onSelect(color) }
                    .semantics { contentDescription = color.name.lowercase().replaceFirstChar(Char::uppercase) }
                    .border(2.dp, if (isSelected) colors.ink else Color.Transparent, CircleShape).padding(6.dp).clip(CircleShape).background(NudgeTheme.tone(color).fill),
                contentAlignment = Alignment.Center,
            ) {
                if (isSelected) Icon(Icons.Rounded.Check, contentDescription = null, tint = if (colors.isDark) colors.background else Color.White, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IconChoice(choices: List<IconCatalog.Choice>, selected: String, color: CategoryColor, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    val colors = NudgeTheme.colors
    val tone = NudgeTheme.tone(color)
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(6.dp), maxItemsInEachRow = 6) {
        choices.forEach { choice ->
            val isSelected = choice.key == selected
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(if (isSelected) tone.soft else Color.Transparent)
                    .selectable(isSelected, role = Role.RadioButton) { onSelect(choice.key) }.semantics { contentDescription = choice.label },
                contentAlignment = Alignment.Center,
            ) {
                Icon(choice.vector, contentDescription = null, tint = if (isSelected) tone.ink else colors.inkSecondary, modifier = Modifier.size(24.dp))
            }
        }
    }
}
