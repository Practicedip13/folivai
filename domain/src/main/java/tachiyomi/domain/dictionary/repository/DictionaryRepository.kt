package tachiyomi.domain.dictionary.repository

import tachiyomi.domain.dictionary.model.BaseForm
import tachiyomi.domain.dictionary.model.DictionaryEntry

/** Words are found whatever their case and accents are. */
interface DictionaryRepository {

    suspend fun getEntries(word: String): List<DictionaryEntry>

    /** What [word] is an irregular form of. */
    suspend fun getIrregularBases(word: String): List<BaseForm>

    /** Words that start with [prefix], those with the most meanings first. */
    suspend fun getWordsStartingWith(prefix: String, limit: Int): List<String>
}
