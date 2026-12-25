package tachiyomi.domain.dictionary.interactor

import dev.zacsweers.metro.Inject
import tachiyomi.domain.dictionary.repository.DictionaryRepository
import tachiyomi.domain.dictionary.service.WordForms

@Inject
class SuggestWords(
    private val repository: DictionaryRepository,
    private val lookUpWord: LookUpWord,
) {
    suspend fun await(typed: String): List<String> {
        val prefix = WordForms.termIn(typed)
        if (prefix.isEmpty()) return emptyList()
        val words = repository.getWordsStartingWith(prefix, LIMIT)
        // "ran" has no entry, but leads to "run"
        val isForm = words.none { it.equals(prefix, ignoreCase = true) } && lookUpWord.await(prefix).isNotEmpty()
        return if (isForm) listOf(prefix) + words else words
    }

    private companion object {
        const val LIMIT = 30
    }
}
