package eu.kanade.tachiyomi.source.book.dropbox

import eu.kanade.tachiyomi.source.book.BookFile
import kotlin.time.Instant

/** The books in a Dropbox folder, kept up to date with the changes Dropbox reports. */
class DropboxListing {

    private val files = mutableMapOf<String, DropboxEntry>()

    val books: List<BookFile> get() = files.values.map { it.toBook() }

    fun apply(changes: List<DropboxEntry>) {
        changes.forEach { entry ->
            val path = entry.path ?: return@forEach
            // Whatever was at the path is gone, with everything in it if it was a folder
            if (entry.tag != "folder") files.keys.removeAll { it == path || it.startsWith("$path/") }
            if (entry.tag == "folder") files.keys.removeAll { it == path }
            if (entry.tag == "file" && BookFile.isBook(entry.name)) files[path] = entry
        }
    }

    private fun DropboxEntry.toBook() = BookFile(
        // Stays the same when the file is moved or renamed
        id = "$id.${name.substringAfterLast('.').lowercase()}",
        name = name,
        modified = Instant.parseOrNull(modified)?.toEpochMilliseconds() ?: 0,
        size = size,
        version = rev,
    )
}
