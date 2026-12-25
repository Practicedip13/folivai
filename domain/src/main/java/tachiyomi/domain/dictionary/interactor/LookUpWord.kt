package tachiyomi.domain.dictionary.interactor

import dev.zacsweers.metro.Inject
import tachiyomi.domain.dictionary.model.DictionaryEntry
import tachiyomi.domain.dictionary.model.PartOfSpeech
import tachiyomi.domain.dictionary.repository.DictionaryRepository
import tachiyomi.domain.dictionary.service.WordForms

@Inject
class LookUpWord(
    private val repository: DictionaryRepository,
) {
    /** What the word or phrase in [text] means, and after it what the words it is a form of mean. */
    suspend fun await(text: String): List<DictionaryEntry> {
        val term = WordForms.termIn(text)
        if (term.isEmpty() || term.length > MAX_LENGTH) return emptyList()
        return lookUp(term).ifEmpty {
            if (term.endsWith("'s")) lookUp(term.removeSuffix("'s")) else emptyList()
        }
    }

    private suspend fun lookUp(term: String): List<DictionaryEntry> {
        // "Turkey" and "turkey" are both found, and the one that was written is meant
        val own = repository.getEntries(term).sortedByDescending { it.word == term }
        val irregular = repository.getIrregularBases(term)
        // "his" isn't more than one "hi"
        val regular = if (own.any { it.partOfSpeech !in INFLECTED }) emptyList() else WordForms.regularBases(term)
        val bases = irregular + regular.filter { base -> irregular.none { it.partOfSpeech == base.partOfSpeech } }
        val ofBases = bases.distinct().flatMap { base ->
            repository.getEntries(base.word).filter { it.partOfSpeech == base.partOfSpeech }
        }
        return (own + ofBases).distinct()
    }

    private companion object {
        const val MAX_LENGTH = 80
        val INFLECTED = setOf(PartOfSpeech.Noun, PartOfSpeech.Verb, PartOfSpeech.Adjective, PartOfSpeech.Adverb)
    }
}
