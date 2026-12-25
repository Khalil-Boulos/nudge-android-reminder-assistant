package com.nudge.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.nudge.app.ui.theme.NudgeTheme
import com.nudge.app.ui.theme.medium

/** The basic line of a settings card: icon, title, explanation, and whatever belongs on the right. */
@Composable
fun SettingRow(
    title: String,
    modifier: Modifier = Modifier,
    text: String? = null,
    icon: ImageVector? = null,
    titleColor: Color = NudgeTheme.colors.ink,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = 60.dp).padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { RowContent(title, text, icon, titleColor, trailing) }
}

@Composable
private fun RowScope.RowContent(title: String, text: String?, icon: ImageVector?, titleColor: Color, trailing: (@Composable RowScope.() -> Unit)?) {
    val colors = NudgeTheme.colors
    if (icon != null) {
        Icon(icon, contentDescription = null, tint = if (titleColor == colors.ink) colors.inkSecondary else titleColor, modifier = Modifier.padding(end = 16.dp).size(22.dp))
    }
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.bodyLarge.medium(), color = titleColor)
        if (text != null) Text(text, style = MaterialTheme.typography.bodySmall, color = colors.inkSecondary, modifier = Modifier.padding(top = 2.dp))
    }
    if (trailing != null) Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically, content = trailing)
}

/** Leads somewhere else; [value] shows the current choice. */
@Composable
fun NavigationRow(title: String, onClick: () -> Unit, modifier: Modifier = Modifier, text: String? = null, value: String? = null, icon: ImageVector? = null) {
    SettingRow(title, modifier, text, icon, onClick = onClick) {
        if (value != null) Text(value, style = MaterialTheme.typography.bodyMedium, color = NudgeTheme.colors.inkSecondary)
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = NudgeTheme.colors.inkFaint, modifier = Modifier.size(22.dp))
    }
}

@Composable
fun SwitchRow(
    title: String, isOn: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, text: String? = null, icon: ImageVector? = null, enabled: Boolean = true,
) {
    Row(
        modifier.fillMaxWidth().toggleable(isOn, enabled, Role.Switch, onValueChange = onChange).alpha(if (enabled) 1f else 0.45f)
            .heightIn(min = 60.dp).padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { RowContent(title, text, icon, NudgeTheme.colors.ink) { NudgeSwitch(isOn) } }
}

@Composable
private fun NudgeSwitch(isOn: Boolean) {
    val colors = NudgeTheme.colors
    Switch(
        checked = isOn, onCheckedChange = null,
        colors = SwitchDefaults.colors(
            checkedTrackColor = colors.ink, checkedThumbColor = colors.card, checkedBorderColor = colors.ink,
            uncheckedTrackColor = colors.inset, uncheckedThumbColor = colors.inkSecondary, uncheckedBorderColor = colors.inkFaint,
        ),
    )
}

/** One line of a list where a single option can be picked. */
@Composable
fun OptionRow(title: String, isSelected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, text: String? = null, icon: ImageVector? = null, trailing: (@Composable RowScope.() -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth().selectable(isSelected, role = Role.RadioButton, onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 24.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowContent(title, text, icon, NudgeTheme.colors.ink) {
            trailing?.invoke(this)
            if (isSelected) Icon(Icons.Rounded.Check, contentDescription = null, tint = NudgeTheme.colors.signalText, modifier = Modifier.size(22.dp))
        }
    }
}

/** A plain action in a sheet. */
@Composable
fun ActionRow(title: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier, text: String? = null, value: String? = null, color: Color = NudgeTheme.colors.ink) {
    Row(
        modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 54.dp).padding(horizontal = 24.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowContent(title, text, icon, color) {
            if (value != null) Text(value, style = MaterialTheme.typography.bodyMedium, color = NudgeTheme.colors.inkSecondary)
        }
    }
}
