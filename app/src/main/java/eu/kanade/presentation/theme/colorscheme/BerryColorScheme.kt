package eu.kanade.presentation.theme.colorscheme

import androidx.compose.ui.graphics.Color

/** The paper of [FolivaiColorScheme] with berries, with moss as the accent */
internal object BerryColorScheme : BaseColorScheme() {

    override val darkScheme = FolivaiColorScheme.darkScheme.copy(
        primary = Color(0xFFF4B0C4),
        onPrimary = Color(0xFF511A30),
        primaryContainer = Color(0xFF6C3046),
        onPrimaryContainer = Color(0xFFFFD9E3),
        inversePrimary = Color(0xFF7D3550),
        secondary = Color(0xFFF4B0C4),
        onSecondary = Color(0xFF511A30),
        secondaryContainer = Color(0xFF4E3640),
        onSecondaryContainer = Color(0xFFF6DBE3),
        tertiary = Color(0xFFB9D08F),
        onTertiary = Color(0xFF26370A),
        tertiaryContainer = Color(0xFF3A5018),
        onTertiaryContainer = Color(0xFFD5E6B8),
        surfaceTint = Color(0xFFF4B0C4),
    )

    override val lightScheme = FolivaiColorScheme.lightScheme.copy(
        primary = Color(0xFF7D3550),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFF9D9E2),
        onPrimaryContainer = Color(0xFF34081B),
        inversePrimary = Color(0xFFF4B0C4),
        secondary = Color(0xFF7D3550),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFF1DCE3),
        onSecondaryContainer = Color(0xFF43202E),
        tertiary = Color(0xFF4F6B2E),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFD5E6B8),
        onTertiaryContainer = Color(0xFF172504),
        surfaceTint = Color(0xFF7D3550),
    )
}
