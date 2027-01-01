package eu.kanade.presentation.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import eu.kanade.tachiyomi.R

/**
 * Literata, a typeface made for reading books on screens. A file for each weight, since phones of Xiaomi show their own
 * font in place of a variable one.
 */
val BookFontFamily = FontFamily(
    Font(R.font.literata_regular, FontWeight.Normal),
    Font(R.font.literata_semibold, FontWeight.SemiBold),
)

/** Titles are set as they are in a book. Everything that is read at a glance keeps the font of the system. */
internal val FolivaiTypography = Typography().run {
    copy(
        displayLarge = displayLarge.asTitle().smaller(),
        displayMedium = displayMedium.asTitle().smaller(),
        displaySmall = displaySmall.asTitle().smaller(),
        headlineLarge = headlineLarge.asTitle().smaller(),
        headlineMedium = headlineMedium.asTitle().smaller(),
        headlineSmall = headlineSmall.asTitle().smaller(),
        titleLarge = titleLarge.asTitle().smaller(),
        titleMedium = titleMedium.smaller(),
        titleSmall = titleSmall.smaller(),
        bodyLarge = bodyLarge.smaller(),
        bodyMedium = bodyMedium.smaller(),
        bodySmall = bodySmall.smaller(),
        labelLarge = labelLarge.smaller(),
        labelMedium = labelMedium.smaller(),
    )
}

private fun TextStyle.asTitle() = copy(fontFamily = BookFontFamily, fontWeight = FontWeight.SemiBold)

/** A little smaller than Material's sizes, but never below its smallest one, so that small text stays readable. */
private fun TextStyle.smaller() = copy(
    fontSize = (fontSize.value * TEXT_SCALE).coerceAtLeast(MIN_TEXT_SIZE).sp,
    lineHeight = (lineHeight.value * TEXT_SCALE).sp,
)

private const val TEXT_SCALE = 0.93f
private const val MIN_TEXT_SIZE = 11f
