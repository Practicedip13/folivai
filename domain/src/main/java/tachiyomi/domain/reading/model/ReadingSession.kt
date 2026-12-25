package tachiyomi.domain.reading.model

import tachiyomi.domain.manga.model.ContentType
import kotlin.time.Duration
import kotlin.time.Instant

data class ReadingSession(
    val mangaId: Long,
    val readAt: Instant,
    val duration: Duration,
    val contentType: ContentType,
)
