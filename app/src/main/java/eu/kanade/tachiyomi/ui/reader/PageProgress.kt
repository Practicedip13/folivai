package eu.kanade.tachiyomi.ui.reader

import tachiyomi.domain.manga.model.ContentType.Companion.TEXT_PROGRESS_MAX

/** Turns a page of a novel or book into the progress it's stored as, and back into the same page. */
object PageProgress {

    fun progressOf(page: Int, pageCount: Int): Int {
        val last = pageCount - 1
        return if (page >= last) TEXT_PROGRESS_MAX else (page.toLong() * TEXT_PROGRESS_MAX / last).toInt()
    }

    fun pageOf(progress: Int, pageCount: Int): Int {
        val last = pageCount - 1
        // Rounded up, as the progress was rounded down
        val page = (progress.toLong() * last + TEXT_PROGRESS_MAX - 1) / TEXT_PROGRESS_MAX
        return page.toInt().coerceIn(0, last.coerceAtLeast(0))
    }
}
