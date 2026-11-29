package com.roomsplits.app.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

internal val LightColors = lightColorScheme(
    primary = Color(0xFF0B6E5F),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFA6F2DF),
    onPrimaryContainer = Color(0xFF00201B),
    secondary = Color(0xFF4A635D),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCCE8E0),
    onSecondaryContainer = Color(0xFF06201B),
    tertiary = Color(0xFF8A5100),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFDCBE),
    onTertiaryContainer = Color(0xFF2C1600),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF6FAF8),
    onBackground = Color(0xFF171D1B),
    surface = Color(0xFFF6FAF8),
    onSurface = Color(0xFF171D1B),
    surfaceVariant = Color(0xFFDAE5E1),
    onSurfaceVariant = Color(0xFF3F4946),
    outline = Color(0xFF6F7976),
    outlineVariant = Color(0xFFBEC9C5),
    inverseSurface = Color(0xFF2B3230),
    inverseOnSurface = Color(0xFFECF2EF),
    inversePrimary = Color(0xFF8AD5C3),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF0F5F2),
    surfaceContainer = Color(0xFFEAEFEC),
    surfaceContainerHigh = Color(0xFFE4E9E6),
    surfaceContainerHighest = Color(0xFFDFE4E1),
    surfaceBright = Color(0xFFF6FAF8),
    surfaceDim = Color(0xFFD6DBD8),
    scrim = Color(0xFF000000),
)

internal val DarkColors = darkColorScheme(
    primary = Color(0xFF8AD5C3),
    onPrimary = Color(0xFF00382F),
    primaryContainer = Color(0xFF005045),
    onPrimaryContainer = Color(0xFFA6F2DF),
    secondary = Color(0xFFB1CCC4),
    onSecondary = Color(0xFF1C3530),
    secondaryContainer = Color(0xFF334B46),
    onSecondaryContainer = Color(0xFFCCE8E0),
    tertiary = Color(0xFFFFB870),
    onTertiary = Color(0xFF4A2800),
    tertiaryContainer = Color(0xFF693C00),
    onTertiaryContainer = Color(0xFFFFDCBE),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0F1513),
    onBackground = Color(0xFFDEE4E1),
    surface = Color(0xFF0F1513),
    onSurface = Color(0xFFDEE4E1),
    surfaceVariant = Color(0xFF3F4946),
    onSurfaceVariant = Color(0xFFBEC9C5),
    outline = Color(0xFF899390),
    outlineVariant = Color(0xFF3F4946),
    inverseSurface = Color(0xFFDEE4E1),
    inverseOnSurface = Color(0xFF2B3230),
    inversePrimary = Color(0xFF0B6E5F),
    surfaceContainerLowest = Color(0xFF0A0F0E),
    surfaceContainerLow = Color(0xFF171D1B),
    surfaceContainer = Color(0xFF1B2120),
    surfaceContainerHigh = Color(0xFF252B2A),
    surfaceContainerHighest = Color(0xFF303634),
    surfaceBright = Color(0xFF353B39),
    surfaceDim = Color(0xFF0F1513),
    scrim = Color(0xFF000000),
)

/** Money-direction colours that Material's scheme has no role for. */
@Immutable
data class ExtendedColors(
    val positive: Color,
    val onPositiveContainer: Color,
    val positiveContainer: Color,
    val negative: Color,
    val onNegativeContainer: Color,
    val negativeContainer: Color,
    val avatarPalette: List<Color>,
)

internal val LightExtendedColors = ExtendedColors(
    positive = Color(0xFF1B7F3B),
    positiveContainer = Color(0xFFC8F2CF),
    onPositiveContainer = Color(0xFF00210B),
    negative = Color(0xFFC2410C),
    negativeContainer = Color(0xFFFFDBCF),
    onNegativeContainer = Color(0xFF380D00),
    avatarPalette = listOf(
        Color(0xFF0B6E5F), Color(0xFF3B5BA9), Color(0xFF8E4585), Color(0xFFB4541A),
        Color(0xFF2E7D32), Color(0xFF6A4FB3), Color(0xFFAD3A4F), Color(0xFF00798C),
    ),
)

internal val DarkExtendedColors = ExtendedColors(
    positive = Color(0xFF7DDB8F),
    positiveContainer = Color(0xFF005321),
    onPositiveContainer = Color(0xFFC8F2CF),
    negative = Color(0xFFFFB59A),
    negativeContainer = Color(0xFF7A2E00),
    onNegativeContainer = Color(0xFFFFDBCF),
    avatarPalette = listOf(
        Color(0xFF4FB3A1), Color(0xFF7F9BE6), Color(0xFFD38BC8), Color(0xFFF0965A),
        Color(0xFF7CC47F), Color(0xFFA990F0), Color(0xFFEB7F92), Color(0xFF4DC3D6),
    ),
)
