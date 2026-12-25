package tachiyomi.data.reading

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import tachiyomi.data.Database
import tachiyomi.data.subscribeToList
import tachiyomi.data.subscribeToOneOrNull
import tachiyomi.domain.reading.model.ReadingSession
import tachiyomi.domain.reading.repository.ReadingRepository
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class ReadingRepositoryImpl(
    private val database: Database,
) : ReadingRepository {

    override fun getSessionsSince(since: Instant): Flow<List<ReadingSession>> {
        return database.reading_sessionQueries
            .getSince(since) { mangaId, readAt, duration, contentType ->
                ReadingSession(mangaId, readAt, duration.milliseconds, contentType)
            }
            .subscribeToList()
    }

    override suspend fun getSessionsByMangaIds(mangaIds: List<Long>): Map<Long, List<Pair<Instant, Duration>>> {
        return database.reading_sessionQueries
            .getByMangaIds(mangaIds) { mangaId, readAt, duration -> mangaId to (readAt to duration.milliseconds) }
            .awaitAsList()
            .groupBy({ it.first }, { it.second })
    }

    override fun getPageCounts(): Flow<Map<Long, Int>> {
        return database.paper_bookQueries
            .getPageCounts { mangaId, pageCount -> mangaId to pageCount }
            .subscribeToList()
            .map { it.toMap() }
    }

    override suspend fun getPageCount(mangaId: Long): Int? {
        return database.paper_bookQueries.getPageCount(mangaId).awaitAsOneOrNull()
    }

    override suspend fun setPageCount(mangaId: Long, pageCount: Int) {
        database.paper_bookQueries.upsert(mangaId, pageCount)
    }

    override fun getRating(mangaId: Long): Flow<Int?> {
        return database.ratingQueries.getByMangaId(mangaId).subscribeToOneOrNull()
    }

    override suspend fun setRating(mangaId: Long, halfStars: Int?) {
        if (halfStars == null) {
            database.ratingQueries.delete(mangaId)
        } else {
            database.ratingQueries.upsert(mangaId, halfStars)
        }
    }
}
