package com.nudge.app.ui.common

import androidx.activity.BackEventCompat
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.nudge.app.ui.theme.NudgeTheme

/** A screen above the tabs. */
inline fun <reified T : Any> NavGraphBuilder.page(
    nav: NavHostController,
    noinline enter: (AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition?)? = null,
    noinline popExit: (AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition?)? = null,
    noinline content: @Composable AnimatedContentScope.(NavBackStackEntry) -> Unit,
) = composable<T>(enterTransition = enter, popExitTransition = popExit) { entry -> BackPreview(nav, entry) { content(entry) } }

/**
 * Swiping back turns the screen on top into a card and dims the one below, so the two are easy to tell apart while the
 * finger decides. [liftOff] moves the card. [isCard] tells which screens on top do this.
 */
@Composable
fun AnimatedContentScope.BackPreview(
    nav: NavHostController, entry: NavBackStackEntry, isCard: (top: NavBackStackEntry) -> Boolean = { true }, content: @Composable () -> Unit,
) {
    val isPreview = remember(transition.targetState) {
        val top = nav.currentBackStackEntry
        // Until the finger lets go, the screen that leaves is still the current one, and the one that appears is not yet.
        (transition.targetState == EnterExitState.Visible) != (top == entry) && top != null && isCard(top)
    }
    val look = when {
        !isPreview -> Modifier
        transition.targetState == EnterExitState.Visible -> dimmed()
        else -> card()
    }
    Box(Modifier.fillMaxSize().then(look)) { content() }
}

/** The card shrinks a little, away from the edge the finger came from. It only fades once the finger has let go. */
fun liftOff(edge: Int): ExitTransition {
    val direction = if (edge == BackEventCompat.EDGE_RIGHT) -1 else 1
    return scaleOut(tween(MILLIS, easing = LinearOutSlowInEasing), targetScale = 0.9f) +
        slideOutHorizontally(tween(MILLIS, easing = LinearOutSlowInEasing)) { width -> direction * width * 3 / 100 } +
        fadeOut(tween(MILLIS / 3, delayMillis = MILLIS * 2 / 3))
}

@Composable
private fun AnimatedContentScope.card(): Modifier {
    val corner by transition.animateDp({ tween(MILLIS, easing = LinearOutSlowInEasing) }, label = "corner") { if (it == EnterExitState.Visible) 0.dp else 36.dp }
    val edge = NudgeTheme.colors.hairline
    return Modifier.graphicsLayer {
        shape = RoundedCornerShape(corner)
        clip = true
    }.drawWithContent {
        drawContent()
        // Half of the line lies outside and is cut off.
        drawRoundRect(edge, cornerRadius = CornerRadius(corner.toPx()), style = Stroke(2.dp.toPx()))
    }
}

@Composable
private fun AnimatedContentScope.dimmed(): Modifier {
    val strength = if (NudgeTheme.colors.isDark) 0.5f else 0.16f
    val dim by transition.animateFloat({ tween(MILLIS / 3, delayMillis = MILLIS * 2 / 3) }, label = "dim") { if (it == EnterExitState.Visible) 0f else strength }
    return Modifier.drawWithContent {
        drawContent()
        drawRect(Color.Black, alpha = dim)
    }
}

/** From the first touch to the end, for a swipe that is not held. */
private const val MILLIS = 300
