package tachiyomi.domain.highlight.repository

import kotlinx.coroutines.flow.Flow
import tachiyomi.domain.highlight.model.Highlight
import tachiyomi.domain.highlight.model.HighlightColor
import tachiyomi.domain.highlight.model.HighlightWithBook

interface HighlightRepository {

    fun getByChapterId(chapterId: Long): Flow<List<Highlight>>

    /** The newest come first. */
    fun getAllWithBook(): Flow<List<HighlightWithBook>>

    suspend fun getByMangaIds(mangaIds: List<Long>): Map<Long, List<Highlight>>

    suspend fun insert(highlight: Highlight)

    suspend fun update(id: Long, note: String, color: HighlightColor)

    suspend fun delete(id: Long)
}
