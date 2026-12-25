package eu.kanade.tachiyomi.source.book

import com.hippo.unifile.UniFile

/** A place that keeps books as files. */
interface BookShelf {

    suspend fun list(): List<BookFile>

    /** The book with [id], or an error that says why there is none. */
    suspend fun find(id: String): BookFile

    /** The file of [book] if it can be read right away, or null if it has to be fetched first. */
    suspend fun getAvailableFile(book: BookFile): UniFile?

    /** The file of the book with [id], fetched if needed. */
    suspend fun open(id: String): UniFile

    /** Looks into the book with [id] without opening it to read, so nothing has to stay on the device for it. */
    suspend fun <T> inspect(id: String, block: (UniFile) -> T): T = block(open(id))
}

/**
 * @param id what the shelf finds the book by. It ends in the extension of the file, and is the url of the entry, so it
 * has to stay the same.
 * @param version changes when the contents do.
 */
data class BookFile(
    val id: String,
    val name: String,
    val modified: Long,
    val size: Long,
    val version: String,
) {
    companion object {
        private val EXTENSIONS = setOf("epub", "pdf")

        fun isBook(name: String): Boolean =
            !name.startsWith('.') && name.substringAfterLast('.', "").lowercase() in EXTENSIONS
    }
}
