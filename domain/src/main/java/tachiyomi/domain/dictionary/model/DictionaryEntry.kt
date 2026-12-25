package tachiyomi.domain.dictionary.model

import androidx.compose.runtime.Immutable

/** What a word means as one [partOfSpeech]. */
@Immutable
data class DictionaryEntry(
    val word: String,
    val partOfSpeech: PartOfSpeech,
    /** In the International Phonetic Alphabet. */
    val pronunciation: String?,
    val meanings: List<Meaning>,
) {
    @Immutable
    data class Meaning(
        val definition: String,
        val examples: List<String>,
        val synonyms: List<String>,
    )
}

/** @property code what stands for it in the dictionary file. */
enum class PartOfSpeech(val code: Char) {
    Noun('n'),
    Verb('v'),
    Adjective('a'),
    Adverb('r'),
    Pronoun('p'),
    Preposition('i'),
    Conjunction('c'),
    Determiner('d'),
    HelpingVerb('x'),
}

/** The word that another one is a form of, such as "go" for "went". */
data class BaseForm(val word: String, val partOfSpeech: PartOfSpeech)
