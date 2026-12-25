package tachiyomi.data.highlight

import app.cash.sqldelight.async.coroutines.awaitAsList
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.Flow
import tachiyomi.data.Database
import tachiyomi.data.subscribeToList
import tachiyomi.domain.highlight.model.Highlight
import tachiyomi.domain.highlight.model.HighlightColor
import tachiyomi.domain.highlight.model.HighlightWithBook
import tachiyomi.domain.highlight.repository.HighlightRepository
import tachiyomi.domain.manga.model.MangaCover
import kotlin.time.Instant

@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class HighlightRepositoryImpl(
    private val database: Database,
) : HighlightRepository {

    override fun getByChapterId(chapterId: Long): Flow<List<Highlight>> {
        return database.highlightQueries.getByChapterId(chapterId, ::mapHighlight).subscribeToList()
    }

    override fun getAllWithBook(): Flow<List<HighlightWithBook>> {
        return database.highlightQueries
            .getAllWithBook {
                    id,
                    mangaId,
                    chapterId,
                    section,
                    start,
                    end,
                    progress,
                    quote,
                    note,
                    color,
                    createdAt,
                    title,
                    author,
                    sourceId,
                    favorite,
                    thumbnailUrl,
                    coverLastModified,
                ->
                HighlightWithBook(
                    highlight = mapHighlight(
                        id, mangaId, chapterId, section, start, end, progress, quote, note, color, createdAt,
                    ),
                    title = title,
                    author = author,
                    cover = MangaCover(mangaId, sourceId, favorite, thumbnailUrl, coverLastModified),
                )
            }
            .subscribeToList()
    }

    override suspend fun getByMangaIds(mangaIds: List<Long>): Map<Long, List<Highlight>> {
        return database.highlightQueries.getByMangaIds(mangaIds, ::mapHighlight)
            .awaitAsList()
            .groupBy { it.mangaId }
    }

    override suspend fun insert(highlight: Highlight) {
        database.highlightQueries.insert(
            mangaId = highlight.mangaId,
            chapterId = highlight.chapterId,
            section = highlight.range?.section,
            startOffset = highlight.range?.start,
            endOffset = highlight.range?.end,
            progress = highlight.progress,
            quote = highlight.quote,
            note = highlight.note,
            color = highlight.color,
            createdAt = highlight.createdAt,
        )
    }

    override suspend fun update(id: Long, note: String, color: HighlightColor) {
        database.highlightQueries.update(note, color, id)
    }

    override suspend fun delete(id: Long) {
        database.highlightQueries.delete(id)
    }

    private fun mapHighlight(
        id: Long,
        mangaId: Long,
        chapterId: Long,
        section: Int?,
        startOffset: Int?,
        endOffset: Int?,
        progress: Int,
        quote: String,
        note: String,
        color: HighlightColor,
        createdAt: Instant,
    ) = Highlight(
        id = id,
        mangaId = mangaId,
        chapterId = chapterId,
        range = if (section != null && startOffset != null && endOffset != null) {
            Highlight.Range(section, startOffset, endOffset)
        } else {
            null
        },
        progress = progress,
        quote = quote,
        note = note,
        color = color,
        createdAt = createdAt,
    )
}
