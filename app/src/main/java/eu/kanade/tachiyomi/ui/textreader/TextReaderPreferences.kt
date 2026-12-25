// Adapted from https://github.com/lnreader/lnreader
// Copyright (c) 2021 Rajarshee Chatterjee, MIT
package eu.kanade.tachiyomi.ui.textreader

import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.core.common.preference.getEnum
import tachiyomi.domain.highlight.model.HighlightColor
import tachiyomi.i18n.MR

@Inject
@SingleIn(AppScope::class)
class TextReaderPreferences(
    preferenceStore: PreferenceStore,
) {

    val fontSize: Preference<Int> = preferenceStore.getInt("text_reader_font_size", 18)

    /** In percent of the font size. */
    val lineHeight: Preference<Int> = preferenceStore.getInt("text_reader_line_height", 160)

    val margin: Preference<Int> = preferenceStore.getInt("text_reader_margin", 20)

    val font: Preference<Font> = preferenceStore.getEnum("text_reader_font", Font.Book)

    val alignment: Preference<Alignment> = preferenceStore.getEnum("text_reader_alignment", Alignment.Start)

    private val lightTheme: Preference<Theme> = preferenceStore.getEnum("text_reader_theme", Theme.Paper)

    private val darkTheme: Preference<Theme> = preferenceStore.getEnum("text_reader_theme_dark", Theme.Night)

    /** The page follows the app into the dark, and each of the two is chosen while it is in use. */
    fun theme(isAppDark: Boolean): Preference<Theme> = if (isAppDark) darkTheme else lightTheme

    /** In percent of the normal speed. */
    val speechRate: Preference<Int> = preferenceStore.getInt("text_reader_speech_rate", 100)

    /** The color that was used last. */
    val highlightColor: Preference<HighlightColor> =
        preferenceStore.getEnum("text_reader_highlight_color", HighlightColor.Amber)

    enum class Font(val titleRes: StringResource, val css: String) {
        Book(MR.strings.text_reader_font_book, "Literata, serif"),
        Sans(MR.strings.text_reader_font_sans, "sans-serif"),
        Serif(MR.strings.text_reader_font_serif, "serif"),
        Mono(MR.strings.text_reader_font_mono, "monospace"),
    }

    enum class Alignment(val titleRes: StringResource, val css: String) {
        Start(MR.strings.text_reader_align_start, "start"),
        Justify(MR.strings.text_reader_align_justify, "justify"),
    }

    enum class Theme(
        val titleRes: StringResource,
        val background: Long,
        val text: Long,
        val accent: Long,
    ) {
        Paper(MR.strings.text_reader_theme_paper, 0xFFFAF7EE, 0xFF1E1F18, 0xFF2C6442),
        White(MR.strings.text_reader_theme_white, 0xFFFFFFFF, 0xFF000000, 0xFF2F6B4F),
        Sepia(MR.strings.text_reader_theme_sepia, 0xFFF7DFC6, 0xFF593100, 0xFF8A3F00),
        Mist(MR.strings.text_reader_theme_mist, 0xFFDCE5E2, 0xFF000000, 0xFF24573F),
        Night(MR.strings.text_reader_theme_night, 0xFF151A14, 0xFFD9DACD, 0xFF9BD3A9),
        Dusk(MR.strings.text_reader_theme_dusk, 0xFF292832, 0xFFCCCCCC, 0xFF8FD3AF),
        Black(MR.strings.text_reader_theme_black, 0xFF000000, 0xFFB3B3B3, 0xFF8FD3AF),
        ;

        val isDark: Boolean
            get() = this == Night || this == Dusk || this == Black
    }

    data class Style(
        val fontSize: Int,
        val lineHeight: Int,
        val margin: Int,
        val font: Font,
        val alignment: Alignment,
        val theme: Theme,
    ) {
        val css: String = listOf(
            "--reader-font-size:${fontSize}px",
            "--reader-line-height:${lineHeight / 100f}",
            "--reader-margin:${margin}px",
            "--reader-font:${font.css}",
            "--reader-align:${alignment.css}",
            "--reader-text:${theme.text.toCssColor()}",
            "--reader-background:${theme.background.toCssColor()}",
            "--reader-accent:${theme.accent.toCssColor()}",
        ).joinToString(";")

        private fun Long.toCssColor(): String = "#%06x".format(this and 0xFFFFFF)
    }

    companion object {
        val FONT_SIZES = 12..36
        val LINE_HEIGHTS = 100..240 step 10
        val MARGINS = 0..64 step 4
        val SPEECH_RATES = 50..250 step 10
    }
}
