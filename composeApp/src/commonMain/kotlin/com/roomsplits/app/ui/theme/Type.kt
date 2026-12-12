package com.roomsplits.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.roomsplits.app.resources.Res
import com.roomsplits.app.resources.plus_jakarta_sans_bold
import com.roomsplits.app.resources.plus_jakarta_sans_extrabold
import com.roomsplits.app.resources.plus_jakarta_sans_medium
import com.roomsplits.app.resources.plus_jakarta_sans_regular
import com.roomsplits.app.resources.plus_jakarta_sans_semibold
import org.jetbrains.compose.resources.Font

/**
 * Plus Jakarta Sans (SIL Open Font License), bundled so every platform looks the same and so ₹ € £ ¥ ฿ ₩
 * always render, including on the Web where there are no system fonts to fall back on.
 */
@Composable
fun appFontFamily(): FontFamily = FontFamily(
    Font(Res.font.plus_jakarta_sans_regular, FontWeight.Normal),
    Font(Res.font.plus_jakarta_sans_medium, FontWeight.Medium),
    Font(Res.font.plus_jakarta_sans_semibold, FontWeight.SemiBold),
    Font(Res.font.plus_jakarta_sans_bold, FontWeight.Bold),
    Font(Res.font.plus_jakarta_sans_extrabold, FontWeight.ExtraBold),
)

@Composable
internal fun appTypography(family: FontFamily): Typography = remember(family) {
    val base = Typography()
    fun TextStyle.styled(weight: FontWeight, tracking: Float? = null) =
        copy(fontFamily = family, fontWeight = weight, letterSpacing = tracking?.em ?: letterSpacing)
    Typography(
        displayLarge = base.displayLarge.styled(FontWeight.ExtraBold, -0.02f),
        displayMedium = base.displayMedium.styled(FontWeight.ExtraBold, -0.02f),
        displaySmall = base.displaySmall.styled(FontWeight.Bold, -0.015f),
        headlineLarge = base.headlineLarge.styled(FontWeight.ExtraBold, -0.015f),
        headlineMedium = base.headlineMedium.styled(FontWeight.Bold, -0.012f),
        headlineSmall = base.headlineSmall.styled(FontWeight.Bold, -0.01f),
        titleLarge = base.titleLarge.styled(FontWeight.Bold, -0.005f),
        titleMedium = base.titleMedium.styled(FontWeight.SemiBold),
        titleSmall = base.titleSmall.styled(FontWeight.SemiBold),
        bodyLarge = base.bodyLarge.styled(FontWeight.Normal).copy(lineHeight = 24.sp),
        bodyMedium = base.bodyMedium.styled(FontWeight.Normal).copy(lineHeight = 21.sp),
        bodySmall = base.bodySmall.styled(FontWeight.Medium).copy(lineHeight = 18.sp),
        labelLarge = base.labelLarge.styled(FontWeight.Bold, 0.005f),
        labelMedium = base.labelMedium.styled(FontWeight.SemiBold, 0.01f),
        labelSmall = base.labelSmall.styled(FontWeight.SemiBold, 0.02f),
    )
}

/** Amounts: tabular figures keep columns of money aligned, and big numbers get tight, confident tracking. */
@Immutable
data class AmountTypography(val large: TextStyle, val medium: TextStyle, val small: TextStyle)

private const val TABULAR = "tnum"

@Composable
internal fun appAmountTypography(family: FontFamily): AmountTypography = remember(family) {
    AmountTypography(
        large = TextStyle(
            fontFamily = family,
            fontSize = 38.sp,
            lineHeight = 46.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.02).em,
            fontFeatureSettings = TABULAR,
        ),
        medium = TextStyle(
            fontFamily = family,
            fontSize = 19.sp,
            lineHeight = 26.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.01).em,
            fontFeatureSettings = TABULAR,
        ),
        small = TextStyle(
            fontFamily = family,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.SemiBold,
            fontFeatureSettings = TABULAR,
        ),
    )
}
