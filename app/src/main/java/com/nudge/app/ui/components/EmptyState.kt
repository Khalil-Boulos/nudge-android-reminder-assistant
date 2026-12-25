package com.nudge.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nudge.app.ui.theme.NudgeColors
import com.nudge.app.ui.theme.NudgeTheme
import com.nudge.app.ui.theme.centered

/** Small scenes built from the same two parts as the logo: an ink stroke and the nudge dot. */
enum class Scene { NUDGE, CLEAR, SEARCH, HABITS, CALENDAR }

/** What a list says when it has nothing to show, and what to do about it. */
@Composable
fun EmptyState(scene: Scene, title: String, text: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        SceneArt(scene)
        Text(
            title, style = MaterialTheme.typography.titleLarge.centered(), color = NudgeTheme.colors.ink,
            modifier = Modifier.padding(top = 18.dp).semantics { heading() },
        )
        Text(
            text, style = MaterialTheme.typography.bodyMedium.centered(), color = NudgeTheme.colors.inkSecondary,
            modifier = Modifier.padding(top = 6.dp).widthIn(max = 300.dp),
        )
        if (action != null) Column(Modifier.padding(top = 18.dp)) { action() }
    }
}

@Composable
fun SceneArt(scene: Scene, modifier: Modifier = Modifier) {
    val colors = NudgeTheme.colors
    // Plays once when it appears, then rests.
    val motion = remember { Animatable(0f) }
    LaunchedEffect(scene) { motion.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 70f)) }
    Canvas(modifier.size(width = 168.dp, height = 104.dp).clearAndSetSemantics { }) {
        when (scene) {
            Scene.NUDGE -> nudge(colors, motion.value)
            Scene.CLEAR -> clear(colors, motion.value)
            Scene.SEARCH -> search(colors, motion.value)
            Scene.HABITS -> habits(colors, motion.value)
            Scene.CALENDAR -> calendar(colors, motion.value)
        }
    }
}

private fun DrawScope.dp(value: Float) = value * density

private fun DrawScope.ground(colors: NudgeColors) =
    drawLine(colors.inkFaint.copy(alpha = 0.6f), Offset(dp(14f), dp(92f)), Offset(size.width - dp(14f), dp(92f)), dp(2f), StrokeCap.Round)

/** The logo in action: the "n" leans over and sets the dot rolling. */
private fun DrawScope.nudge(colors: NudgeColors, t: Float) {
    ground(colors)
    val lean = 0.2f * t
    val base = 86f
    fun at(x: Float, y: Float) = Offset(dp(x + (base - y) * lean), dp(y))
    val left = 34f
    val right = 68f
    val top = 34f
    val r = (right - left) / 2
    val c = r * 0.5523f
    val path = Path().apply {
        moveTo(at(left, base)); lineTo(at(left, top + r))
        cubicTo(at(left, top + r - c), at(left + r - c, top), at(left + r, top))
        cubicTo(at(left + r + c, top), at(right, top + r - c), at(right, top + r))
        lineTo(at(right, base))
    }
    drawPath(path, colors.ink, style = Stroke(dp(12f), cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawCircle(colors.signal, dp(8.5f), Offset(dp(88f + 34f * t), dp(83f)))
    listOf(0f to 14f, 8f to 9f).forEach { (dy, length) ->
        val x = 100f + 6f * t
        drawLine(colors.inkFaint, Offset(dp(x - length), dp(79f + dy)), Offset(dp(x), dp(79f + dy)), dp(2f), StrokeCap.Round, alpha = t.coerceIn(0f, 1f))
    }
}

private fun Path.moveTo(to: Offset) = moveTo(to.x, to.y)
private fun Path.lineTo(to: Offset) = lineTo(to.x, to.y)
private fun Path.cubicTo(a: Offset, b: Offset, c: Offset) = cubicTo(a.x, a.y, b.x, b.y, c.x, c.y)

/** Everything done: the ring has closed and the dots have come to rest. */
private fun DrawScope.clear(colors: NudgeColors, t: Float) {
    ground(colors)
    val middle = Offset(size.width / 2, dp(52f))
    drawCircle(colors.doneSoft, dp(36f), middle)
    drawArc(
        colors.done, -90f, 360f * t.coerceIn(0f, 1f), false, Offset(middle.x - dp(36f), middle.y - dp(36f)),
        Size(dp(72f), dp(72f)), style = Stroke(dp(6f), cap = StrokeCap.Round),
    )
    val tick = Path().apply {
        moveTo(middle.x - dp(14f), middle.y + dp(1f)); lineTo(middle.x - dp(4f), middle.y + dp(11f)); lineTo(middle.x + dp(15f), middle.y - dp(10f))
    }
    val measure = PathMeasure().apply { setPath(tick, false) }
    val drawn = Path()
    measure.getSegment(0f, measure.length * ((t - 0.3f) / 0.7f).coerceIn(0f, 1f), drawn, true)
    drawPath(drawn, colors.done, style = Stroke(dp(6f), cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawCircle(colors.inkFaint, dp(4f), Offset(dp(24f), dp(87f)))
    drawCircle(colors.inkFaint, dp(4f), Offset(size.width - dp(38f), dp(87f)))
    drawCircle(colors.signal, dp(4f), Offset(size.width - dp(26f), dp(87f)))
}

private fun DrawScope.search(colors: NudgeColors, t: Float) {
    val middle = Offset(size.width / 2 - dp(6f), dp(46f))
    listOf(-58f to 20f, -48f to 66f, 52f to 14f, 62f to 58f, 40f to 86f).forEach { (x, y) ->
        drawCircle(colors.inkFaint, dp(3.5f), Offset(middle.x + dp(x), dp(y)))
    }
    drawCircle(colors.card, dp(29f), middle)
    drawCircle(colors.ink, dp(29f), middle, style = Stroke(dp(7f)))
    drawLine(colors.ink, Offset(middle.x + dp(22f), middle.y + dp(22f)), Offset(middle.x + dp(38f), middle.y + dp(38f)), dp(9f), StrokeCap.Round)
    drawCircle(colors.signal, dp(6f), Offset(middle.x + dp(-8f + 8f * t), middle.y + dp(6f - 6f * t)))
}

/** Small steps that add up. */
private fun DrawScope.habits(colors: NudgeColors, t: Float) {
    ground(colors)
    repeat(5) { i ->
        val grown = ((t * 1.4f) - i * 0.1f).coerceIn(0f, 1.1f)
        val radius = dp(6f + i * 2.6f) * grown
        val at = Offset(dp(26f + i * 27f + i * i * 0.6f), dp(90f) - radius)
        drawCircle(if (i == 4) colors.signal else colors.ink.copy(alpha = 0.18f + i * 0.2f), radius, at)
    }
}

private fun DrawScope.calendar(colors: NudgeColors, t: Float) {
    val columns = 7
    repeat(4) { row ->
        repeat(columns) { column ->
            val at = Offset(size.width / 2 + dp((column - 3) * 20f), dp(18f + row * 22f))
            if (row == 1 && column == 4) {
                drawCircle(colors.signal, dp(4f + 4.5f * t), at)
            } else {
                drawCircle(colors.inkFaint, dp(4f), at, alpha = if (row == 0 && column < 2) 0.35f else 1f)
            }
        }
    }
}
