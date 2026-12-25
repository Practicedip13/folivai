package tachiyomi.domain.reading.repository

import kotlinx.coroutines.flow.Flow
import tachiyomi.domain.reading.model.ReadingSession
import kotlin.time.Duration
import kotlin.time.Instant

interface ReadingRepository {

    fun getSessionsSince(since: Instant): Flow<List<ReadingSession>>

    /** When each entry was read and for how long. */
    suspend fun getSessionsByMangaIds(mangaIds: List<Long>): Map<Long, List<Pair<Instant, Duration>>>

    /** Page counts of the books that are read on paper, by the id of their entry. */
    fun getPageCounts(): Flow<Map<Long, Int>>

    suspend fun getPageCount(mangaId: Long): Int?

    suspend fun setPageCount(mangaId: Long, pageCount: Int)

    /** In half stars, null while there is none. */
    fun getRating(mangaId: Long): Flow<Int?>

    suspend fun setRating(mangaId: Long, halfStars: Int?)
}
