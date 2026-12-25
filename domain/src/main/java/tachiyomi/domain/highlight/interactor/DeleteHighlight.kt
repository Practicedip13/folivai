package tachiyomi.domain.highlight.interactor

import dev.zacsweers.metro.Inject
import tachiyomi.domain.highlight.repository.HighlightRepository

@Inject
class DeleteHighlight(
    private val repository: HighlightRepository,
) {
    suspend fun await(id: Long) = repository.delete(id)
}
