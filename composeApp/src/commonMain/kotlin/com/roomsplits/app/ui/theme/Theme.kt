package com.roomsplits.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush

private val LocalExtendedColors = staticCompositionLocalOf { LightExtendedColors }
private val LocalSpacing = staticCompositionLocalOf { Spacing() }
private val LocalAmountTypography = staticCompositionLocalOf<AmountTypography> { error("RoomSplitsTheme is missing") }

@Composable
fun RoomSplitsTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val family = appFontFamily()
    CompositionLocalProvider(
        LocalExtendedColors provides if (darkTheme) DarkExtendedColors else LightExtendedColors,
        LocalSpacing provides Spacing(),
        LocalAmountTypography provides appAmountTypography(family),
    ) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            typography = appTypography(family),
            shapes = AppShapes,
            content = content,
        )
    }
}

val MaterialTheme.extendedColors: ExtendedColors
    @Composable @ReadOnlyComposable
    get() = LocalExtendedColors.current

val MaterialTheme.spacing: Spacing
    @Composable @ReadOnlyComposable
    get() = LocalSpacing.current

val MaterialTheme.amountTypography: AmountTypography
    @Composable @ReadOnlyComposable
    get() = LocalAmountTypography.current

/** The signature indigo → violet gradient. */
val MaterialTheme.heroBrush: Brush
    @Composable @ReadOnlyComposable
    get() = Brush.linearGradient(LocalExtendedColors.current.hero)
