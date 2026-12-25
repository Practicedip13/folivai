package tachiyomi.domain.reading.interactor

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import tachiyomi.domain.reading.repository.ReadingRepository

@Inject
class GetPaperBookPages(
    private val repository: ReadingRepository,
) {
    suspend fun await(mangaId: Long): Int? = repository.getPageCount(mangaId)

    fun subscribe(): Flow<Map<Long, Int>> = repository.getPageCounts()
}

@Inject
class SetPaperBookPages(
    private val repository: ReadingRepository,
) {
    suspend fun await(mangaId: Long, pageCount: Int) = repository.setPageCount(mangaId, pageCount)
}
