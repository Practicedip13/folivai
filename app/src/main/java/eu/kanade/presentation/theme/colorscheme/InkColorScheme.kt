package eu.kanade.presentation.theme.colorscheme

import androidx.compose.ui.graphics.Color

/** The paper of [FolivaiColorScheme] with ink on paper, with an amber accent */
internal object InkColorScheme : BaseColorScheme() {

    override val darkScheme = FolivaiColorScheme.darkScheme.copy(
        primary = Color(0xFFA9C8EA),
        onPrimary = Color(0xFF0F3050),
        primaryContainer = Color(0xFF2A4765),
        onPrimaryContainer = Color(0xFFCFE0F4),
        inversePrimary = Color(0xFF33557A),
        secondary = Color(0xFFA9C8EA),
        onSecondary = Color(0xFF0F3050),
        secondaryContainer = Color(0xFF2F3F50),
        onSecondaryContainer = Color(0xFFD3E2F2),
        tertiary = Color(0xFFF0BE6D),
        onTertiary = Color(0xFF442B00),
        tertiaryContainer = Color(0xFF5E4004),
        onTertiaryContainer = Color(0xFFFFDDA9),
        surfaceTint = Color(0xFFA9C8EA),
    )

    override val lightScheme = FolivaiColorScheme.lightScheme.copy(
        primary = Color(0xFF33557A),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFCFE0F4),
        onPrimaryContainer = Color(0xFF0A1E33),
        inversePrimary = Color(0xFFA9C8EA),
        secondary = Color(0xFF33557A),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFDAE4EF),
        onSecondaryContainer = Color(0xFF1B3348),
        tertiary = Color(0xFF855600),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFFBDCA5),
        onTertiaryContainer = Color(0xFF2B1A00),
        surfaceTint = Color(0xFF33557A),
    )
}
