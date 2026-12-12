package com.roomsplits.app.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/*
 * "Ink & Saffron": a deep ink-indigo brand colour with a warm saffron accent, on warm paper whites (light)
 * or deep ink (dark). Green and coral are kept for money direction only (owed / owe), so they never get
 * confused with the brand. Text pairs meet WCAG AA contrast (4.5:1) in both modes.
 */

private object Ink {
    val indigo = Color(0xFF4C46D8)
    val indigoDeep = Color(0xFF3B36B8)
    val indigoSoft = Color(0xFFC3C0FF)
    val violet = Color(0xFF7B4BD6)
    val violetDeep = Color(0xFF5B2FA8)
    val saffron = Color(0xFF9A5B00)
    val saffronSoft = Color(0xFFFFB95C)
}

internal val LightColors = lightColorScheme(
    primary = Ink.indigo,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE2DFFF),
    onPrimaryContainer = Color(0xFF14105E),
    secondary = Color(0xFF5D5C72),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE3E0F9),
    onSecondaryContainer = Color(0xFF1A1A2C),
    tertiary = Ink.saffron,
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFDDB3),
    onTertiaryContainer = Color(0xFF2E1800),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFFCFAF7),
    onBackground = Color(0xFF1B1B21),
    surface = Color(0xFFFCFAF7),
    onSurface = Color(0xFF1B1B21),
    surfaceVariant = Color(0xFFE5E1EC),
    onSurfaceVariant = Color(0xFF47464F),
    outline = Color(0xFF78767F),
    outlineVariant = Color(0xFFC9C5D0),
    inverseSurface = Color(0xFF302F36),
    inverseOnSurface = Color(0xFFF3EFF6),
    inversePrimary = Ink.indigoSoft,
    surfaceTint = Ink.indigo,
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF6F3EF),
    surfaceContainer = Color(0xFFF0EDE9),
    surfaceContainerHigh = Color(0xFFEAE7E3),
    surfaceContainerHighest = Color(0xFFE4E1DD),
    surfaceBright = Color(0xFFFCFAF7),
    surfaceDim = Color(0xFFDCD8D3),
    scrim = Color(0xFF000000),
)

internal val DarkColors = darkColorScheme(
    primary = Ink.indigoSoft,
    onPrimary = Color(0xFF24208A),
    primaryContainer = Ink.indigoDeep,
    onPrimaryContainer = Color(0xFFE2DFFF),
    secondary = Color(0xFFC7C4DD),
    onSecondary = Color(0xFF2F2F42),
    secondaryContainer = Color(0xFF45455A),
    onSecondaryContainer = Color(0xFFE3E0F9),
    tertiary = Ink.saffronSoft,
    onTertiary = Color(0xFF4A2800),
    tertiaryContainer = Color(0xFF6E3E00),
    onTertiaryContainer = Color(0xFFFFDDB3),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0D0E17),
    onBackground = Color(0xFFE5E1EA),
    surface = Color(0xFF0D0E17),
    onSurface = Color(0xFFE5E1EA),
    surfaceVariant = Color(0xFF47464F),
    onSurfaceVariant = Color(0xFFC9C5D0),
    outline = Color(0xFF928F99),
    outlineVariant = Color(0xFF3A3944),
    inverseSurface = Color(0xFFE5E1EA),
    inverseOnSurface = Color(0xFF302F36),
    inversePrimary = Ink.indigo,
    surfaceTint = Ink.indigoSoft,
    surfaceContainerLowest = Color(0xFF08090F),
    surfaceContainerLow = Color(0xFF15161F),
    surfaceContainer = Color(0xFF1A1B25),
    surfaceContainerHigh = Color(0xFF242530),
    surfaceContainerHighest = Color(0xFF2F303B),
    surfaceBright = Color(0xFF33343F),
    surfaceDim = Color(0xFF0D0E17),
    scrim = Color(0xFF000000),
)

/** Roles Material's scheme has no slot for: money direction, the brand gradient, and tile tints. */
@Immutable
data class ExtendedColors(
    val positive: Color,
    val onPositiveContainer: Color,
    val positiveContainer: Color,
    val negative: Color,
    val onNegativeContainer: Color,
    val negativeContainer: Color,
    /** The signature gradient behind headline balances. */
    val hero: List<Color>,
    val onHero: Color,
    val onHeroMuted: Color,
    /** Distinct, harmonious hues for avatars and tiles (categories, group types). */
    val avatarPalette: List<Color>,
    /** How strongly a palette hue tints a tile's background (it's drawn at this alpha over the surface). */
    val tileTintAlpha: Float,
)

internal val LightExtendedColors = ExtendedColors(
    positive = Color(0xFF137A3F),
    positiveContainer = Color(0xFFC9F2D5),
    onPositiveContainer = Color(0xFF00210E),
    negative = Color(0xFFC2410C),
    negativeContainer = Color(0xFFFFDBCC),
    onNegativeContainer = Color(0xFF3A0E00),
    hero = listOf(Ink.indigo, Ink.violet),
    onHero = Color(0xFFFFFFFF),
    onHeroMuted = Color(0xD9FFFFFF),
    avatarPalette = listOf(
        Color(0xFF4C46D8), // indigo
        Color(0xFFB45F00), // saffron
        Color(0xFF0E7C7B), // teal
        Color(0xFFC2416B), // rose
        Color(0xFF7E4BC9), // violet
        Color(0xFF1F8A55), // emerald
        Color(0xFF2E6FD1), // sky
        Color(0xFF9A3E8E), // plum
    ),
    tileTintAlpha = 0.14f,
)

internal val DarkExtendedColors = ExtendedColors(
    positive = Color(0xFF6FDB97),
    positiveContainer = Color(0xFF0B4F2A),
    onPositiveContainer = Color(0xFFC9F2D5),
    negative = Color(0xFFFFB08F),
    negativeContainer = Color(0xFF7A2E09),
    onNegativeContainer = Color(0xFFFFDBCC),
    hero = listOf(Ink.indigoDeep, Ink.violetDeep),
    onHero = Color(0xFFFFFFFF),
    onHeroMuted = Color(0xCCFFFFFF),
    avatarPalette = listOf(
        Color(0xFF9C98FF),
        Color(0xFFFFB95C),
        Color(0xFF5CCFC9),
        Color(0xFFFF8FB0),
        Color(0xFFC3A1FF),
        Color(0xFF6FDB97),
        Color(0xFF8DB8FF),
        Color(0xFFE59AD9),
    ),
    tileTintAlpha = 0.20f,
)
