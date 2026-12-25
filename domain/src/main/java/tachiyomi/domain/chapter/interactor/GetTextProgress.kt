package tachiyomi.domain.chapter.interactor

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import tachiyomi.domain.chapter.repository.ChapterRepository

@Inject
class GetTextProgress(
    private val chapterRepository: ChapterRepository,
) {

    fun subscribe(): Flow<Map<Long, Float>> = chapterRepository.getTextProgressAsFlow()
}
