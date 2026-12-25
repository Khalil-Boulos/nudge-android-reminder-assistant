package com.nudge.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.nudge.app.R

@OptIn(ExperimentalTextApi::class)
private fun onest(weight: FontWeight) =
    Font(R.font.onest, weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))

/** Onest, one variable font file for every weight. Scripts it lacks fall back to the system font. */
val Onest = FontFamily(onest(FontWeight.Normal), onest(FontWeight.Medium), onest(FontWeight.SemiBold), onest(FontWeight.Bold))

private fun style(size: Int, line: Int, weight: FontWeight, tracking: Double = 0.0) = TextStyle(
    fontFamily = Onest, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp, letterSpacing = tracking.em,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

val NudgeTypography = Typography(
    displayLarge = style(56, 60, FontWeight.SemiBold, -0.045),
    displayMedium = style(44, 48, FontWeight.SemiBold, -0.04),
    displaySmall = style(36, 42, FontWeight.SemiBold, -0.035),
    headlineLarge = style(30, 36, FontWeight.SemiBold, -0.03),
    headlineMedium = style(26, 32, FontWeight.SemiBold, -0.025),
    headlineSmall = style(22, 28, FontWeight.SemiBold, -0.02),
    titleLarge = style(19, 26, FontWeight.SemiBold, -0.015),
    titleMedium = style(16, 22, FontWeight.SemiBold, -0.01),
    titleSmall = style(14, 20, FontWeight.SemiBold),
    bodyLarge = style(16, 23, FontWeight.Normal, -0.005),
    bodyMedium = style(14, 20, FontWeight.Normal),
    bodySmall = style(13, 18, FontWeight.Normal),
    labelLarge = style(14, 20, FontWeight.SemiBold),
    labelMedium = style(12, 16, FontWeight.Medium),
    labelSmall = style(11, 14, FontWeight.Medium, 0.01),
)

/** Digits of equal width, for times and counts that sit above one another. */
fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")

fun TextStyle.medium(): TextStyle = copy(fontWeight = FontWeight.Medium)

/** Centered, with lines of similar length instead of a single word left over at the end. */
fun TextStyle.centered(): TextStyle = copy(textAlign = TextAlign.Center, lineBreak = LineBreak.Heading)
