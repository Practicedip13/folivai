package tachiyomi.domain.highlight.interactor

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import tachiyomi.domain.highlight.model.Highlight
import tachiyomi.domain.highlight.model.HighlightWithBook
import tachiyomi.domain.highlight.repository.HighlightRepository

@Inject
class GetHighlights(
    private val repository: HighlightRepository,
) {
    fun subscribe(chapterId: Long): Flow<List<Highlight>> = repository.getByChapterId(chapterId)

    fun subscribeAll(): Flow<List<HighlightWithBook>> = repository.getAllWithBook()
}
