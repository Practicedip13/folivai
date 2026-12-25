package eu.kanade.tachiyomi.source.book.dropbox

import eu.kanade.tachiyomi.source.book.BookFile
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test

class DropboxListingTest {

    private val json = Json { ignoreUnknownKeys = true }

    private fun file(path: String, id: String = path, rev: String = "1") =
        DropboxEntry("file", path.substringAfterLast('/'), "id:$id", path.lowercase(), "2026-01-02T03:04:05Z", rev, 10)

    private fun DropboxListing.names() = books.map { it.name }

    @Test
    fun `reads an answer of the api`() {
        val result = json.decodeFromString<DropboxListResult>(
            """
            {"entries": [
              {".tag": "folder", "name": "Books", "path_lower": "/books", "path_display": "/Books", "id": "id:f"},
              {".tag": "file", "name": "Deep Work.EPUB", "path_lower": "/books/deep work.epub",
               "path_display": "/Books/Deep Work.EPUB", "id": "id:a4ayc_80_OEAAAAAAAAAXw", "rev": "a1c10ce0dd78",
               "size": 7212, "server_modified": "2015-05-12T15:50:38Z", "client_modified": "2015-05-12T15:50:38Z",
               "is_downloadable": true, "sharing_info": {"read_only": true}},
              {".tag": "deleted", "name": "old.pdf", "path_lower": "/old.pdf"}
            ], "cursor": "ZtkX9_EHj3x7PMkVuFIhwKYXEpwpLwyxp9vMKomUhllil9q7eWiAu", "has_more": false}
            """,
        )
        val books = DropboxListing().apply { apply(result.entries) }.books

        books shouldBe listOf(
            BookFile("id:a4ayc_80_OEAAAAAAAAAXw.epub", "Deep Work.EPUB", 1431445838000, 7212, "a1c10ce0dd78"),
        )
    }

    @Test
    fun `keeps only books`() {
        val listing = DropboxListing()
        listing.apply(listOf(file("/a.pdf"), file("/b.docx"), file("/.hidden.epub"), file("/pdf")))
        listing.names() shouldBe listOf("a.pdf")
    }

    @Test
    fun `follows changes`() {
        val listing = DropboxListing()
        listing.apply(listOf(file("/x/a.pdf"), file("/x/y/b.epub"), file("/xz.pdf"), file("/c.pdf", id = "c")))
        // Deleting a folder is reported once, for the folder, and a move as a deletion and a new file
        listing.apply(
            listOf(
                DropboxEntry("deleted", "x", path = "/x"),
                DropboxEntry("deleted", "c.pdf", path = "/c.pdf"),
                file("/moved/c.pdf", id = "c", rev = "2"),
            ),
        )
        listing.names() shouldContainExactlyInAnyOrder listOf("xz.pdf", "c.pdf")
        listing.books.find { it.id == "id:c.pdf" }?.version shouldBe "2"
    }

    @Test
    fun `a folder that is listed keeps what is in it`() {
        val listing = DropboxListing()
        listing.apply(listOf(file("/x/a.pdf"), DropboxEntry("folder", "x", path = "/x")))
        listing.names() shouldBe listOf("a.pdf")
    }
}
