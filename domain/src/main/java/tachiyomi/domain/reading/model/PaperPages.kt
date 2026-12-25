package tachiyomi.domain.reading.model

import tachiyomi.domain.manga.model.ContentType.Companion.TEXT_PROGRESS_MAX

/** Pages of a paper book as reading progress, which is out of [TEXT_PROGRESS_MAX]. */
object PaperPages {

    /** Rounded up, so [at] gives the same page back. */
    fun progressOf(page: Int, pageCount: Int): Int {
        if (page >= pageCount) return TEXT_PROGRESS_MAX
        val parts = page.coerceAtLeast(0).toLong() * TEXT_PROGRESS_MAX
        return ((parts + pageCount - 1) / pageCount).toInt()
    }

    fun at(progress: Int, pageCount: Int): Int =
        (progress.coerceIn(0, TEXT_PROGRESS_MAX).toLong() * pageCount / TEXT_PROGRESS_MAX).toInt()
}
