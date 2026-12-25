package eu.kanade.tachiyomi.source.book.shelf

/** Tells whether two places mean the same book, though they write its title and its author in their own way. */
class BookKey(title: String, author: String?) {

    private val title = title.withoutAdditions().lowercase().filter { it.isLetterOrDigit() }
        // A title of only signs is still a title
        .ifEmpty { title }

    private val surname = author?.substringBefore(',')?.trim()?.substringAfterLast(' ')?.lowercase()?.ifEmpty { null }

    fun isSameBook(other: BookKey): Boolean =
        title == other.title && (surname == null || other.surname == null || surname == other.surname)
}

/** Without the subtitle, and the series that Goodreads adds, as in "Mort (Discworld, #4)". */
internal fun String.withoutAdditions(): String = substringBefore(" (").substringBefore(": ")
