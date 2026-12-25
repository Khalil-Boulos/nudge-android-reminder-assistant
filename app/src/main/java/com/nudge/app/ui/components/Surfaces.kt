package com.nudge.app.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.nudge.app.ui.theme.NudgeTheme
import com.nudge.app.ui.theme.Tone

/** Space between the screen edge and content. */
val ScreenPadding = 20.dp

/** Keeps lines readable on tablets and unfolded phones. */
val MaxContentWidth = 640.dp

/** The basic building block: a rounded card with a barely-there shadow (light) or edge (dark). */
@Composable
fun NudgeCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    color: Color = NudgeTheme.colors.card,
    shape: Shape = MaterialTheme.shapes.large,
    /** Grows and shrinks smoothly with its content. Set here because an outer animation would cut off the shadow. */
    animatesSize: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = NudgeTheme.colors
    val shadow = if (colors.isDark) {
        Modifier
    } else {
        Modifier.dropShadow(shape, Shadow(radius = 18.dp, color = colors.cardShadow, offset = DpOffset(0.dp, 6.dp)))
    }
    Column(
        modifier
            .then(shadow)
            .clip(shape)
            .background(color)
            .border(1.dp, colors.cardBorder, shape)
            .then(if (animatesSize) Modifier.animateContentSize() else Modifier)
            .then(if (onClick != null) Modifier.clickable(onClickLabel = onClickLabel, onClick = onClick) else Modifier),
        content = content,
    )
}

/** Lets a sideways-scrolling row run from edge to edge inside a padded list. */
fun Modifier.fullBleed(padding: Dp = ScreenPadding): Modifier = layout { measurable, constraints ->
    val width = constraints.maxWidth + padding.roundToPx() * 2
    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(constraints.maxWidth, placeable.height) { placeable.place((constraints.maxWidth - width) / 2, 0) }
}

/** Separates rows inside a card. [inset] aligns it with the text rather than the edge. */
@Composable
fun Hairline(modifier: Modifier = Modifier, inset: Dp = 0.dp) {
    Box(modifier.padding(start = inset).fillMaxWidth().height(1.dp).background(NudgeTheme.colors.hairline))
}

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    count: Int? = null,
    titleColor: Color = NudgeTheme.colors.ink,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 40.dp).padding(start = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = titleColor, modifier = Modifier.semantics { heading() })
        if (count != null) {
            Text(
                count.toString(), style = MaterialTheme.typography.titleMedium, color = NudgeTheme.colors.inkSecondary,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        Spacer(Modifier.weight(1f))
        trailing()
    }
}

/** A small round badge with an icon, used wherever something has a colour of its own. */
@Composable
fun ToneIcon(icon: ImageVector, tone: Tone, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    Box(modifier.size(size).clip(CircleShape).background(tone.soft), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = tone.ink, modifier = Modifier.size(size * 0.5f))
    }
}

@Composable
fun Dot(color: Color, modifier: Modifier = Modifier, size: Dp = 8.dp) {
    Box(modifier.size(size).clip(CircleShape).background(color))
}

/** Centres content and stops it from stretching across a wide screen. */
@Composable
fun ReadableWidth(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = MaxContentWidth).fillMaxWidth()) { content() }
    }
}
