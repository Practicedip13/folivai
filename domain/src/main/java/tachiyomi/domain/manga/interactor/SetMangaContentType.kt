package tachiyomi.domain.manga.interactor

import dev.zacsweers.metro.Inject
import tachiyomi.domain.chapter.interactor.UpdateChapter
import tachiyomi.domain.chapter.model.ChapterUpdate
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.manga.model.ContentType
import tachiyomi.domain.manga.model.MangaUpdate
import tachiyomi.domain.manga.repository.MangaRepository

@Inject
class SetMangaContentType(
    private val mangaRepository: MangaRepository,
    private val chapterRepository: ChapterRepository,
    private val updateChapter: UpdateChapter,
) {

    suspend fun await(mangaId: Long, type: ContentType) {
        val previous = mangaRepository.getMangaById(mangaId).contentType
        if (previous == type) return

        val updated = mangaRepository.update(MangaUpdate(mangaId) { contentType = type })
        if (!updated || previous.isText == type.isText) return

        // A page number means nothing to the text reader, nor its progress to the image reader
        val chapterUpdates = chapterRepository.getChapterByMangaId(mangaId)
            .filter { it.lastPageRead > 0 }
            .map { ChapterUpdate(it.id) { lastPageRead = 0 } }
        updateChapter.awaitAll(chapterUpdates)
    }
}
