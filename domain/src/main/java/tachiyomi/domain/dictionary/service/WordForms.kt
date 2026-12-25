package tachiyomi.domain.dictionary.service

import tachiyomi.domain.dictionary.model.BaseForm
import tachiyomi.domain.dictionary.model.PartOfSpeech

object WordForms {

    /** The word or phrase in [text] as it was selected in a book, without what surrounds it there. */
    fun termIn(text: String): String = text
        .filterNot { it == SOFT_HYPHEN || it == ZERO_WIDTH_SPACE }
        .replace('’', '\'')
        .replace(WHITESPACE, " ")
        .trim { !it.isLetterOrDigit() }

    /**
     * What [word] may be a regular form of. Not all of them are words.
     *
     * The endings are those of Morphy, the lookup of WordNet.
     */
    fun regularBases(word: String): List<BaseForm> {
        val lowercase = word.lowercase()
        // "pass" isn't more than one "pas"
        if (lowercase.endsWith("ss")) return emptyList()
        return ENDINGS.flatMap { (partOfSpeech, endings) ->
            endings
                .filter { (ending, _) -> lowercase.length > ending.length + 1 && lowercase.endsWith(ending) }
                .map { (ending, base) -> BaseForm(lowercase.removeSuffix(ending) + base, partOfSpeech) }
        }
    }

    private const val SOFT_HYPHEN = '\u00AD'
    private const val ZERO_WIDTH_SPACE = '\u200B'
    private val WHITESPACE = Regex("\\s+")

    private val ENDINGS = mapOf(
        PartOfSpeech.Noun to listOf(
            "s" to "",
            "ses" to "s",
            "ves" to "f",
            "xes" to "x",
            "zes" to "z",
            "ches" to "ch",
            "shes" to "sh",
            "men" to "man",
            "ies" to "y",
        ),
        PartOfSpeech.Verb to listOf(
            "s" to "",
            "ies" to "y",
            "es" to "e",
            "es" to "",
            "ed" to "e",
            "ed" to "",
            "ing" to "e",
            "ing" to "",
        ),
        PartOfSpeech.Adjective to listOf(
            "er" to "",
            "est" to "",
            "er" to "e",
            "est" to "e",
        ),
    )
}
