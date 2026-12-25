package tachiyomi.domain.highlight.interactor

import dev.zacsweers.metro.Inject
import tachiyomi.domain.highlight.model.Highlight
import tachiyomi.domain.highlight.model.HighlightColor
import tachiyomi.domain.highlight.repository.HighlightRepository

@Inject
class SaveHighlight(
    private val repository: HighlightRepository,
) {
    suspend fun await(highlight: Highlight) = repository.insert(highlight)

    suspend fun awaitUpdate(id: Long, note: String, color: HighlightColor) = repository.update(id, note.trim(), color)
}
