package tachiyomi.domain.reading.interactor

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import tachiyomi.domain.reading.repository.ReadingRepository

@Inject
class GetRating(
    private val repository: ReadingRepository,
) {
    /** In half stars, up to 10, or null while there is none. */
    fun subscribe(mangaId: Long): Flow<Int?> = repository.getRating(mangaId)
}

@Inject
class SetRating(
    private val repository: ReadingRepository,
) {
    /** @param halfStars null takes the rating back. */
    suspend fun await(mangaId: Long, halfStars: Int?) = repository.setRating(mangaId, halfStars)
}
