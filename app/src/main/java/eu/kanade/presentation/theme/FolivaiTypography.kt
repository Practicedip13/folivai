package eu.kanade.presentation.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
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
        displayLarge = displayLarge.asTitle(),
        displayMedium = displayMedium.asTitle(),
        displaySmall = displaySmall.asTitle(),
        headlineLarge = headlineLarge.asTitle(),
        headlineMedium = headlineMedium.asTitle(),
        headlineSmall = headlineSmall.asTitle(),
        titleLarge = titleLarge.asTitle(),
    )
}

private fun TextStyle.asTitle() = copy(fontFamily = BookFontFamily, fontWeight = FontWeight.SemiBold)
