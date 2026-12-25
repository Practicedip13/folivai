package tachiyomi.domain.highlight.model

import tachiyomi.domain.manga.model.MangaCover
import kotlin.time.Instant

/** @param progress how far into the chapter it is, counted as the reading progress of the chapter is. */
data class Highlight(
    val id: Long,
    val mangaId: Long,
    val chapterId: Long,
    val range: Range?,
    val progress: Int,
    val quote: String,
    val note: String,
    val color: HighlightColor,
    val createdAt: Instant,
) {
    /** Characters [start] to [end] in the text of the file at [section] of a book. */
    data class Range(val section: Int, val start: Int, val end: Int)
}

data class HighlightWithBook(
    val highlight: Highlight,
    val title: String,
    val author: String?,
    val cover: MangaCover,
)

enum class HighlightColor(val code: Int) {
    Amber(0),
    Leaf(1),
    Rose(2),
    Sky(3),
    ;

    companion object {
        fun fromCode(code: Int): HighlightColor = entries.find { it.code == code } ?: Amber
    }
}
