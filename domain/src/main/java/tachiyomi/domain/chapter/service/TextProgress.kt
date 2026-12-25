package tachiyomi.domain.chapter.service

import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.ContentType.Companion.TEXT_PROGRESS_MAX

/** How much of an entry that is read as text has been read, from 0 to 1, where every file counts the same. */
fun List<Chapter>.textProgress(): Double {
    if (isEmpty()) return 0.0
    return sumOf { if (it.read) 1.0 else it.lastPageRead.toDouble() / TEXT_PROGRESS_MAX } / size
}

/** The page of a book with [pageCount] pages that [progress] is at. Only the end of the book is its last page. */
fun pagesRead(progress: Double, pageCount: Long): Double =
    if (progress >= 1) {
        pageCount.toDouble()
    } else {
        // 0.29 * 100 is 28.999999999999996
        (progress * pageCount + ROUNDING_ERROR).toLong().toDouble()
    }

private const val ROUNDING_ERROR = 1e-6
