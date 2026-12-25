package eu.kanade.tachiyomi.data.backup.models

import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber
import tachiyomi.domain.highlight.model.Highlight
import tachiyomi.domain.highlight.model.HighlightColor
import kotlin.time.Instant

@Serializable
data class BackupReadingSession(
    @ProtoNumber(1) val readAt: Long,
    @ProtoNumber(2) val duration: Long,
)

@Serializable
data class BackupHighlight(
    @ProtoNumber(1) val chapterUrl: String,
    @ProtoNumber(2) val quote: String,
    @ProtoNumber(3) val note: String = "",
    @ProtoNumber(4) val color: Int = 0,
    @ProtoNumber(5) val createdAt: Long,
    @ProtoNumber(6) val progress: Int = 0,
    @ProtoNumber(7) val section: Int? = null,
    @ProtoNumber(8) val start: Int? = null,
    @ProtoNumber(9) val end: Int? = null,
) {
    fun toHighlight() = Highlight(
        id = -1L,
        mangaId = -1L,
        chapterId = -1L,
        range = if (section != null && start != null && end != null) Highlight.Range(section, start, end) else null,
        progress = progress,
        quote = quote,
        note = note,
        color = HighlightColor.fromCode(color),
        createdAt = Instant.fromEpochMilliseconds(createdAt),
    )
}

fun Highlight.toBackupHighlight(chapterUrl: String) = BackupHighlight(
    chapterUrl = chapterUrl,
    quote = quote,
    note = note,
    color = color.code,
    createdAt = createdAt.toEpochMilliseconds(),
    progress = progress,
    section = range?.section,
    start = range?.start,
    end = range?.end,
)
