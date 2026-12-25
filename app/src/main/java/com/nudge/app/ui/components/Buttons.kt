package com.nudge.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.nudge.app.ui.theme.NudgeTheme

enum class ButtonKind { PRIMARY, SECONDARY, QUIET, DANGER }

/** Pill-shaped and at least 48 dp tall. One [ButtonKind.PRIMARY] per screen. */
@Composable
fun NudgeButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.PRIMARY,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    /** Lower, for top bars; the touch target keeps its full size. */
    isCompact: Boolean = false,
) {
    val colors = NudgeTheme.colors
    val background = when (kind) {
        ButtonKind.PRIMARY -> colors.ink
        ButtonKind.SECONDARY -> colors.inset
        ButtonKind.QUIET -> Color.Transparent
        ButtonKind.DANGER -> colors.signalSoft
    }
    val content = when (kind) {
        ButtonKind.PRIMARY -> MaterialTheme.colorScheme.onPrimary
        ButtonKind.SECONDARY, ButtonKind.QUIET -> colors.ink
        ButtonKind.DANGER -> colors.signalText
    }
    val interaction = remember { MutableInteractionSource() }
    val isPressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (isPressed) 0.97f else 1f, spring(stiffness = 900f), label = "press")
    val visibility by animateFloatAsState(if (enabled) 1f else 0.35f, label = "enabled")
    Row(
        modifier
            .minimumInteractiveComponentSize()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = visibility
            }
            .clip(CircleShape)
            .background(background)
            .clickable(interaction, ripple(), enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = if (isCompact) 38.dp else 48.dp)
            .padding(horizontal = if (isCompact) 18.dp else 20.dp, vertical = if (isCompact) 6.dp else 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = content, textAlign = TextAlign.Center)
    }
}

/** A text link inside a card or next to a heading. */
@Composable
fun TextAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = NudgeTheme.colors.ink) {
    Box(
        modifier.clip(CircleShape).clickable(role = Role.Button, onClick = onClick).defaultMinSize(minHeight = 40.dp).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun RoundIconButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    background: Color = Color.Transparent,
    tint: Color = NudgeTheme.colors.ink,
    size: Dp = 48.dp,
    iconSize: Dp = 22.dp,
    enabled: Boolean = true,
) {
    Box(
        modifier.size(size).clip(CircleShape).background(background)
            .clickable(enabled = enabled, onClickLabel = null, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else 0.35f),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(iconSize))
    }
}

@Composable
fun BackButton(onClick: () -> Unit) = RoundIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onClick)

@Composable
fun CloseButton(onClick: () -> Unit) = RoundIconButton(Icons.Rounded.Close, "Close", onClick)

/** The nudge dot at its largest: always the way to add something. */
@Composable
fun AddButton(description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = NudgeTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val isPressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (isPressed) 0.92f else 1f, spring(dampingRatio = 0.5f, stiffness = 600f), label = "press")
    Box(
        modifier
            .size(60.dp)
            .scale(scale)
            .dropShadow(CircleShape, Shadow(radius = 16.dp, color = colors.signal.copy(alpha = 0.35f), offset = DpOffset(0.dp, 6.dp)))
            .clip(CircleShape)
            .background(colors.signal)
            .clickable(interaction, ripple(), role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides colors.onSignal) {
            Icon(Icons.Rounded.Add, contentDescription = description, modifier = Modifier.size(28.dp))
        }
    }
}
