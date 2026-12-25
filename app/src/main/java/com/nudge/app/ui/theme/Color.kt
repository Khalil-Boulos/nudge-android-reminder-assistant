package com.nudge.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.nudge.app.domain.model.CategoryColor

/**
 * Ink and signal: everything is drawn in shades of ink, and a single warm colour is reserved for what needs
 * the user's attention. Green only ever means "done". Every text colour here has a contrast of at least
 * 4.5:1 on the surfaces it is used on.
 */
@Immutable
data class NudgeColors(
    val background: Color,
    val card: Color,
    /** Fields, tracks and quiet buttons on top of a card. */
    val inset: Color,
    val ink: Color,
    val inkSecondary: Color,
    /** Outlines and decoration only; too light for text. */
    val inkFaint: Color,
    val hairline: Color,
    val cardBorder: Color,
    val cardShadow: Color,
    val signal: Color,
    val onSignal: Color,
    val signalText: Color,
    val signalSoft: Color,
    val done: Color,
    val onDone: Color,
    val doneText: Color,
    val doneSoft: Color,
    /** The dashboard's hero card is dark in both themes. */
    val hero: Color,
    val onHero: Color,
    val onHeroSecondary: Color,
    val heroTrack: Color,
    val heroSignal: Color,
    val heroDone: Color,
    val isDark: Boolean,
)

val LightNudgeColors = NudgeColors(
    background = Color(0xFFF3F4F6),
    card = Color.White,
    inset = Color(0xFFECEEF1),
    ink = Color(0xFF14161B),
    inkSecondary = Color(0xFF5B616E),
    inkFaint = Color(0xFFB4BAC5),
    hairline = Color(0x1414161B),
    cardBorder = Color(0x0A14161B),
    cardShadow = Color(0x12202636),
    signal = Color(0xFFEE4E26),
    onSignal = Color.White,
    signalText = Color(0xFFC2390F),
    signalSoft = Color(0xFFFDEAE4),
    done = Color(0xFF1F9D63),
    onDone = Color.White,
    doneText = Color(0xFF1B7A4F),
    doneSoft = Color(0xFFE3F4EA),
    hero = Color(0xFF15171C),
    onHero = Color.White,
    onHeroSecondary = Color(0xFFA9AFBB),
    heroTrack = Color(0x26FFFFFF),
    heroSignal = Color(0xFFFF6B4A),
    heroDone = Color(0xFF5FD39B),
    isDark = false,
)

val DarkNudgeColors = NudgeColors(
    background = Color(0xFF0B0C0E),
    card = Color(0xFF16181C),
    inset = Color(0xFF22252B),
    ink = Color(0xFFF2F3F5),
    inkSecondary = Color(0xFFA6ACB8),
    inkFaint = Color(0xFF565C68),
    hairline = Color(0x17FFFFFF),
    cardBorder = Color(0x0FFFFFFF),
    cardShadow = Color.Transparent,
    signal = Color(0xFFFF6B4A),
    onSignal = Color(0xFF14161B),
    signalText = Color(0xFFFF8D72),
    signalSoft = Color(0xFF3A1C13),
    done = Color(0xFF3DBE83),
    onDone = Color(0xFF14161B),
    doneText = Color(0xFF5FD39B),
    doneSoft = Color(0xFF12291D),
    hero = Color(0xFF1A1D22),
    onHero = Color(0xFFF2F3F5),
    onHeroSecondary = Color(0xFFA6ACB8),
    heroTrack = Color(0x21FFFFFF),
    heroSignal = Color(0xFFFF6B4A),
    heroDone = Color(0xFF5FD39B),
    isDark = true,
)

/** Follows the wallpaper: the user's own accent takes the place of the signal colour. */
fun wallpaperNudgeColors(scheme: ColorScheme, isDark: Boolean): NudgeColors {
    val base = if (isDark) DarkNudgeColors else LightNudgeColors
    return base.copy(
        background = if (isDark) scheme.surface else scheme.surfaceContainer,
        card = if (isDark) scheme.surfaceContainer else scheme.surfaceContainerLowest,
        inset = if (isDark) scheme.surfaceContainerHighest else scheme.surfaceContainerHigh,
        ink = scheme.onSurface,
        inkSecondary = scheme.onSurfaceVariant,
        inkFaint = scheme.outlineVariant,
        signal = scheme.primary,
        onSignal = scheme.onPrimary,
        signalText = scheme.primary,
        signalSoft = scheme.primaryContainer,
        hero = if (isDark) scheme.surfaceContainerHigh else scheme.inverseSurface,
        onHero = if (isDark) scheme.onSurface else scheme.inverseOnSurface,
        onHeroSecondary = if (isDark) scheme.onSurfaceVariant else scheme.inverseOnSurface.copy(alpha = 0.72f),
        heroSignal = if (isDark) scheme.primary else scheme.inversePrimary,
    )
}

/** Material components take their colours from here, so pickers, switches and menus match the rest. */
fun NudgeColors.toColorScheme(): ColorScheme {
    val base = if (isDark) darkColorScheme() else lightColorScheme()
    val onInk = if (isDark) Color(0xFF14161B) else Color.White
    return base.copy(
        primary = ink, onPrimary = onInk, primaryContainer = inset, onPrimaryContainer = ink,
        inversePrimary = signal,
        secondary = inkSecondary, onSecondary = onInk, secondaryContainer = inset, onSecondaryContainer = ink,
        tertiary = signalText, onTertiary = onSignal, tertiaryContainer = signalSoft, onTertiaryContainer = signalText,
        background = background, onBackground = ink,
        surface = background, onSurface = ink, surfaceVariant = inset, onSurfaceVariant = inkSecondary, surfaceTint = ink,
        surfaceBright = card, surfaceDim = background,
        surfaceContainerLowest = card, surfaceContainerLow = card, surfaceContainer = card,
        surfaceContainerHigh = card, surfaceContainerHighest = inset,
        inverseSurface = if (isDark) Color(0xFF2B2F36) else Color(0xFF1D2026), inverseOnSurface = Color(0xFFF2F3F5),
        error = signalText, onError = onSignal, errorContainer = signalSoft, onErrorContainer = signalText,
        outline = inkFaint, outlineVariant = hairline,
        scrim = Color.Black,
    )
}

/** One category colour in the three strengths the app uses. */
@Immutable
data class Tone(
    /** Text and icons. */
    val ink: Color,
    /** Dots, bars and other marks. */
    val fill: Color,
    /** Backgrounds behind [ink]. */
    val soft: Color,
)

fun CategoryColor.tone(isDark: Boolean): Tone = if (isDark) {
    when (this) {
        CategoryColor.BLUE -> Tone(Color(0xFF9DC7FF), Color(0xFF63A0F1), Color(0xFF1B2B40))
        CategoryColor.TEAL -> Tone(Color(0xFF7ED5DA), Color(0xFF30B2B9), Color(0xFF112F31))
        CategoryColor.GREEN -> Tone(Color(0xFF8FD8A3), Color(0xFF53B674), Color(0xFF18301F))
        CategoryColor.OLIVE -> Tone(Color(0xFFBFCC8A), Color(0xFF98A850), Color(0xFF282D16))
        CategoryColor.AMBER -> Tone(Color(0xFFE6BE72), Color(0xFFC89522), Color(0xFF35280D))
        CategoryColor.ORANGE -> Tone(Color(0xFFF8B37F), Color(0xFFDC873F), Color(0xFF3B2412))
        CategoryColor.ROSE -> Tone(Color(0xFFFEA8B7), Color(0xFFE4788E), Color(0xFF3D2026))
        CategoryColor.PLUM -> Tone(Color(0xFFEFAADF), Color(0xFFD17CC0), Color(0xFF382133))
        CategoryColor.VIOLET -> Tone(Color(0xFFC5B9FE), Color(0xFFA18DEB), Color(0xFF2B263F))
        CategoryColor.SLATE -> Tone(Color(0xFFBEC4CF), Color(0xFF979FAC), Color(0xFF262A31))
    }
} else {
    when (this) {
        CategoryColor.BLUE -> Tone(Color(0xFF2460AB), Color(0xFF4389E4), Color(0xFFE2EEFF))
        CategoryColor.TEAL -> Tone(Color(0xFF066E73), Color(0xFF089CA2), Color(0xFFDAF2F4))
        CategoryColor.GREEN -> Tone(Color(0xFF007439), Color(0xFF21A357), Color(0xFFDEF3E3))
        CategoryColor.OLIVE -> Tone(Color(0xFF5B6803), Color(0xFF829326), Color(0xFFEBF0DB))
        CategoryColor.AMBER -> Tone(Color(0xFF7D5A00), Color(0xFFB08004), Color(0xFFF8EBD5))
        CategoryColor.ORANGE -> Tone(Color(0xFF904C01), Color(0xFFCB6D00), Color(0xFFFEE8D8))
        CategoryColor.ROSE -> Tone(Color(0xFF9D3852), Color(0xFFD45A77), Color(0xFFFFE6E9))
        CategoryColor.PLUM -> Tone(Color(0xFF8D3E7E), Color(0xFFC060AE), Color(0xFFFBE5F5))
        CategoryColor.VIOLET -> Tone(Color(0xFF644EA5), Color(0xFF8D74DE), Color(0xFFEDEAFF))
        CategoryColor.SLATE -> Tone(Color(0xFF5A616D), Color(0xFF818A99), Color(0xFFEAEDF2))
    }
}
