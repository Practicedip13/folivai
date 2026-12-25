package tachiyomi.data.dictionary

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tachiyomi.domain.dictionary.model.BaseForm
import tachiyomi.domain.dictionary.model.DictionaryEntry
import tachiyomi.domain.dictionary.repository.DictionaryRepository

@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class DictionaryRepositoryImpl(
    private val context: Context,
) : DictionaryRepository {

    private val file by lazy {
        val asset = context.assets.openFd("dictionary.dat")
        DictionaryFile(asset.createInputStream().channel, asset.startOffset)
    }

    override suspend fun getEntries(word: String): List<DictionaryEntry> = withContext(Dispatchers.IO) {
        file.entries(word)
    }

    override suspend fun getIrregularBases(word: String): List<BaseForm> = withContext(Dispatchers.IO) {
        file.irregularBases(word)
    }

    override suspend fun getWordsStartingWith(prefix: String, limit: Int): List<String> = withContext(Dispatchers.IO) {
        file.wordsStartingWith(prefix)
            .groupingBy { it.word }
            .fold(0) { meanings, word -> meanings + word.meanings }
            .entries
            .sortedWith(
                compareByDescending<Map.Entry<String, Int>> { it.key.equals(prefix, ignoreCase = true) }
                    .thenByDescending { it.value }
                    .thenBy { it.key.length },
            )
            .take(limit)
            .map { it.key }
    }
}
