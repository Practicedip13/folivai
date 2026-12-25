package eu.kanade.tachiyomi.source.novel

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import tachiyomi.domain.source.model.NovelSourceIds

/** What a repository tells about a plugin of LNReader. */
@Serializable
data class NovelPluginListing(
    val id: String,
    val name: String,
    val site: String,
    val lang: String,
    val version: String,
    val url: String,
    val iconUrl: String = "",
) {
    val sourceId: Long get() = NovelSourceIds.of(id)

    /** Repositories give the name of the language in itself, some with marks for the direction of the text. */
    val language: String get() = LANGUAGES[lang.filter { it.isLetter() || it == ',' || it == ' ' }] ?: "other"

    fun isNewerThan(other: NovelPluginListing): Boolean {
        val parts = version.versionParts()
        val otherParts = other.version.versionParts()
        return (0 until maxOf(parts.size, otherParts.size))
            .map { parts.getOrElse(it) { 0 }.compareTo(otherParts.getOrElse(it) { 0 }) }
            .firstOrNull { it != 0 } == 1
    }

    private fun String.versionParts() = split('.').map { it.toIntOrNull() ?: 0 }

    companion object {
        private val LANGUAGES = mapOf(
            "Bahasa Indonesia" to "id",
            "English" to "en",
            "Español" to "es",
            "Français" to "fr",
            "Polski" to "pl",
            "Português" to "pt",
            "Tiếng Việt" to "vi",
            "Türkçe" to "tr",
            "Русский" to "ru",
            "Українська" to "uk",
            "العربية" to "ar",
            "ไทย" to "th",
            "বাংলা" to "bn",
            "中文, 汉语, 漢語" to "zh",
            "日本語" to "ja",
            "조선말, 한국어" to "ko",
            "Multi" to "all",
        ).mapKeys { (name, _) -> name.filter { it.isLetter() || it == ',' || it == ' ' } }
    }
}

/** An installed plugin, with what it told about itself when it was installed. */
@Serializable
data class NovelPlugin(
    val listing: NovelPluginListing,
    val details: Details = Details(),
) {
    val sourceId: Long get() = listing.sourceId

    @Serializable
    data class Details(
        val filters: List<Field> = emptyList(),
        val settings: List<Field> = emptyList(),
        val imageHeaders: Map<String, String?> = emptyMap(),
    )

    /** A filter or a setting. */
    @Serializable
    data class Field(
        val key: String,
        val label: String = "",
        val type: String = TEXT,
        val value: JsonElement? = null,
        val options: List<Option> = emptyList(),
    )

    @Serializable
    data class Option(val label: String = "", val value: JsonElement? = null)

    companion object {
        const val TEXT = "Text"
        const val SWITCH = "Switch"

        const val PICKER = "Picker"
        const val CHECKBOXES = "Checkbox"
        const val EXCLUDABLE_CHECKBOXES = "XCheckbox"
        const val MULTI_TEXT = "MultiText"

        const val SELECT = "Select"
        const val CHECKBOX_GROUP = "CheckboxGroup"
    }
}
