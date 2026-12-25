package eu.kanade.presentation.theme.colorscheme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * Colors for the default Folivai theme: leaves on paper, with an amber accent
 */
internal object FolivaiColorScheme : BaseColorScheme() {

    override val darkScheme = darkColorScheme(
        primary = Color(0xFF9BD3A9),
        onPrimary = Color(0xFF0B3820),
        primaryContainer = Color(0xFF255236),
        onPrimaryContainer = Color(0xFFBFEBC9),
        inversePrimary = Color(0xFF2C6442),
        secondary = Color(0xFF9BD3A9),
        onSecondary = Color(0xFF0B3820),
        secondaryContainer = Color(0xFF2F4A37),
        onSecondaryContainer = Color(0xFFC6E8CD),
        tertiary = Color(0xFFF0BE6D),
        onTertiary = Color(0xFF442B00),
        tertiaryContainer = Color(0xFF5E4004),
        onTertiaryContainer = Color(0xFFFFDDA9),
        background = Color(0xFF141812),
        onBackground = Color(0xFFE9E5D8),
        surface = Color(0xFF141812),
        onSurface = Color(0xFFE9E5D8),
        surfaceVariant = Color(0xFF2B3128),
        onSurfaceVariant = Color(0xFFC7C8B9),
        surfaceTint = Color(0xFF9BD3A9),
        inverseSurface = Color(0xFFE9E5D8),
        inverseOnSurface = Color(0xFF30332B),
        error = Color(0xFFF2B8B5),
        onError = Color(0xFF601410),
        errorContainer = Color(0xFF8C1D18),
        onErrorContainer = Color(0xFFF9DEDC),
        outline = Color(0xFF919385),
        outlineVariant = Color(0xFF454A3F),
        surfaceContainerLowest = Color(0xFF0F120D),
        surfaceContainerLow = Color(0xFF1B2019),
        surfaceContainer = Color(0xFF20261D),
        surfaceContainerHigh = Color(0xFF2A3127),
        surfaceContainerHighest = Color(0xFF353C31),
    )

    override val lightScheme = lightColorScheme(
        primary = Color(0xFF2C6442),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFBFE5C8),
        onPrimaryContainer = Color(0xFF0A2A17),
        inversePrimary = Color(0xFF9BD3A9),
        secondary = Color(0xFF2C6442),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFD3E5CF),
        onSecondaryContainer = Color(0xFF173D25),
        tertiary = Color(0xFF855600),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFFBDCA5),
        onTertiaryContainer = Color(0xFF2B1A00),
        background = Color(0xFFFAF7EE),
        onBackground = Color(0xFF1E1F18),
        surface = Color(0xFFFAF7EE),
        onSurface = Color(0xFF1E1F18),
        surfaceVariant = Color(0xFFE7E5D6),
        onSurfaceVariant = Color(0xFF494B3F),
        surfaceTint = Color(0xFF2C6442),
        inverseSurface = Color(0xFF33342B),
        inverseOnSurface = Color(0xFFF4F1E6),
        error = Color(0xFFB3261E),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFF9DEDC),
        onErrorContainer = Color(0xFF410E0B),
        outline = Color(0xFF75776A),
        outlineVariant = Color(0xFFCBCBBB),
        surfaceContainerLowest = Color(0xFFFFFEFA),
        surfaceContainerLow = Color(0xFFF4F1E6),
        surfaceContainer = Color(0xFFEFECDF),
        surfaceContainerHigh = Color(0xFFE9E6D8),
        surfaceContainerHighest = Color(0xFFE2E0D1),
    )
}
