package tachiyomi.domain.backup.model

import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.highlight.model.Highlight
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.track.model.Track
import kotlin.time.Duration
import kotlin.time.Instant

data class RestoredManga(
    val manga: Manga,
    val chapters: List<Chapter>,
    val categoryIds: List<Long>,
    val history: List<RestoredHistory>,
    val tracks: List<Track>,
    val excludedScanlators: List<String>,
    val readingSessions: List<Pair<Instant, Duration>>,
    val highlights: List<RestoredHighlight>,
    val pageCount: Int?,
    val halfStars: Int?,
)

data class RestoredHighlight(
    val chapterUrl: String,
    val highlight: Highlight,
)

data class RestoredHistory(
    val chapterUrl: String,
    val readAt: Instant?,
    val readDuration: Long,
)
