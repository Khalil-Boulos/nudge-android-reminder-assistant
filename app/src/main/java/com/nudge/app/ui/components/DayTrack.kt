package com.nudge.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.nudge.app.ui.theme.NudgeTheme
import java.time.LocalTime

enum class TrackState { DONE, OPEN, OVERDUE }

data class TrackMark(val time: LocalTime, val state: TrackState)

/** Today at a glance: one dot per task along the day, with a marker for the present moment. */
@Composable
fun DayTrack(marks: List<TrackMark>, now: LocalTime, hourLabel: (Int) -> String, description: String, modifier: Modifier = Modifier) {
    val colors = NudgeTheme.colors
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = colors.onHeroSecondary)
    // Six in the morning until midnight suits most days; an earlier task or an early riser widens it.
    val firstHour = minOf(6, marks.minOfOrNull { it.time.hour } ?: 6, now.hour)
    val ticks = remember(firstHour) { (if (firstHour < 6) listOf(0, 6, 12, 18, 24) else listOf(6, 12, 18, 24)) }

    Canvas(modifier.fillMaxWidth().height(58.dp).clearAndSetSemantics { contentDescription = description }) {
        val start = ticks.first() * 60f
        val span = 24 * 60f - start
        val edge = 5.dp.toPx()
        val width = size.width - edge * 2
        fun x(minutes: Float) = edge + (minutes - start) / span * width
        fun x(time: LocalTime) = x(time.hour * 60f + time.minute)
        val base = 32.dp.toPx()
        val lineWidth = 2.dp.toPx()

        drawLine(colors.heroTrack, Offset(edge, base), Offset(size.width - edge, base), lineWidth, StrokeCap.Round)
        val nowX = x(now)
        drawLine(colors.onHero.copy(alpha = 0.45f), Offset(edge, base), Offset(nowX, base), lineWidth, StrokeCap.Round)

        ticks.forEach { hour ->
            val layout = measurer.measure(hourLabel(hour), labelStyle)
            val at = (x(hour * 60f) - layout.size.width / 2f).coerceIn(edge, size.width - edge - layout.size.width)
            drawText(layout, topLeft = Offset(at, base + 12.dp.toPx()))
        }

        drawLine(colors.onHero, Offset(nowX, base - 9.dp.toPx()), Offset(nowX, base + 5.dp.toPx()), lineWidth, StrokeCap.Round)

        // Tasks close together pile up instead of hiding one another.
        val radius = 4.5.dp.toPx()
        val ring = 2.dp.toPx()
        val placed = mutableListOf<Offset>()
        marks.sortedBy { it.time }.forEach { mark ->
            val markX = x(mark.time)
            var level = 0
            while (level < 2 && placed.any { it.y.toInt() == level && kotlin.math.abs(it.x - markX) < radius * 2 }) level++
            placed += Offset(markX, level.toFloat())
            val at = Offset(markX, base - level * (radius * 2 + ring))
            drawCircle(colors.hero, radius + ring, at)
            when (mark.state) {
                TrackState.DONE -> drawCircle(colors.heroDone, radius, at)
                TrackState.OVERDUE -> drawCircle(colors.heroSignal, radius, at)
                TrackState.OPEN -> drawCircle(colors.onHero, radius, at)
            }
        }
    }
}
