package eu.kanade.tachiyomi.data.track.hardcover

import eu.kanade.tachiyomi.data.database.models.Track
import mihon.graphql.hardcover.HardcoverGetLibraryBookQuery
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** A book in the library of the user, with the last time they read it. */
data class HardcoverBook(
    val id: Int,
    val status: Long,
    val rating: Double?,
    val title: String?,
    val slug: String?,
    val pages: Int?,
    val read: Read?,
) {
    data class Read(val id: Int, val pages: Int?, val startedAt: String?, val finishedAt: String?)

    val pagesRead: Int
        get() = when {
            status == Hardcover.PLAN_TO_READ -> 0
            status == Hardcover.COMPLETED -> pages ?: read?.pages ?: 0
            else -> read?.pages ?: 0
        }

    val startedReading: Long get() = read?.startedAt.toEpochMillis()
    val finishedReading: Long get() = read?.finishedAt.toEpochMillis()

    fun copyTo(track: Track) {
        track.library_id = id.toLong()
        track.status = status
        track.score = rating ?: 0.0
        track.last_chapter_read = pagesRead.toDouble()
        track.started_reading_date = startedReading
        track.finished_reading_date = finishedReading
        title?.let { track.title = it }
        slug?.let { track.tracking_url = bookUrl(it) }
        // The edition the user reads can have another number of pages than the one that was searched for
        pages?.let { track.total_chapters = it.toLong() }
    }

    companion object {
        fun bookUrl(slug: String) = "https://hardcover.app/books/$slug"

        fun from(book: HardcoverGetLibraryBookQuery.User_book): HardcoverBook {
            val read = book.user_book_reads.firstOrNull()
            return HardcoverBook(
                id = book.id,
                status = book.status_id.toLong(),
                rating = book.rating,
                title = book.book.title,
                slug = book.book.slug,
                pages = listOf(read?.edition?.pages, book.edition?.pages, book.book.pages).find {
                    it != null && it > 0
                },
                read = read?.let { Read(it.id, it.progress_pages, it.started_at, it.finished_at) },
            )
        }

        fun toDate(epochMillis: Long): String? = epochMillis.takeIf { it > 0 }
            ?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate().toString() }

        private fun String?.toEpochMillis(): Long = this
            ?.let { LocalDate.parse(it).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() }
            ?: 0
    }
}
