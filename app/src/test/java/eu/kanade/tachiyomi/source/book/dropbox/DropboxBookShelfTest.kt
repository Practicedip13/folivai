package eu.kanade.tachiyomi.source.book.dropbox

import android.content.Context
import eu.kanade.tachiyomi.FakeServer
import eu.kanade.tachiyomi.source.book.BookPreferences
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import tachiyomi.core.common.preference.InMemoryPreferenceStore
import tachiyomi.core.common.preference.InMemoryPreferenceStore.InMemoryPreference
import java.io.File
import java.io.IOException

class DropboxBookShelfTest {

    @TempDir
    lateinit var directory: File

    private val server = FakeServer()

    @AfterEach
    fun close() = server.close()

    private val preferences = BookPreferences(
        InMemoryPreferenceStore(
            sequenceOf(
                InMemoryPreference("__PRIVATE_dropbox_tokens", FakeServer.TOKENS, ""),
                InMemoryPreference("dropbox_book_folder", "Books/", ""),
            ),
        ),
    )

    private val shelf by lazy {
        val json = Json { ignoreUnknownKeys = true }
        val context = mockk<Context> {
            every { filesDir } returns directory
            every { cacheDir } returns File(directory, "cache")
        }
        DropboxBookShelf(context, DropboxApi(server.networkHelper, json, preferences), preferences)
    }

    private fun entry(rev: String, name: String = "a.pdf") =
        """{".tag":"file","name":"$name","id":"id:$name","path_lower":"/books/$name","rev":"$rev","size":3}"""

    private fun answerListing(vararg entries: String, cursor: String = "c1", hasMore: Boolean = false) =
        server.answer("""{"entries":[${entries.joinToString()}],"cursor":"$cursor","has_more":$hasMore}""")

    private fun answerDownload(content: String, rev: String) =
        server.answer(content, headers = mapOf("Dropbox-API-Result" to entry(rev)))

    private suspend fun read(id: String) = shelf.open(id).openInputStream().use { it.readBytes().decodeToString() }

    private val saved get() = directory.walk().filter { it.isFile }.map { it.name }.toList()

    @Test
    fun `lists every page and then only asks for changes`() = runTest {
        answerListing(entry("1"), hasMore = true)
        answerListing(entry("1", "b.epub"), cursor = "c2")
        shelf.list().map { it.name } shouldBe listOf("a.pdf", "b.epub")

        answerListing("""{".tag":"deleted","name":"a.pdf","path_lower":"/books/a.pdf"}""", cursor = "c3")
        shelf.list().map { it.name } shouldBe listOf("b.epub")

        server.requests.map { it.path } shouldBe listOf(
            "/2/files/list_folder",
            "/2/files/list_folder/continue",
            "/2/files/list_folder/continue",
        )
        server.requests[0].body shouldContain "\"path\":\"/Books\""
        server.requests[2].body shouldContain "c2"
        server.requests[0].header("Authorization") shouldBe "Bearer access"
    }

    @Test
    fun `lists again when dropbox lost track of the changes`() = runTest {
        answerListing(entry("1"))
        shelf.list() shouldHaveSize 1
        server.answer("""{"error_summary":"reset/"}""", code = 409)
        answerListing(entry("1", "b.epub"))
        shelf.list().map { it.name } shouldBe listOf("b.epub")
    }

    @Test
    fun `downloads a book once and then reads it offline`() = runTest {
        answerDownload("one", rev = "1")
        read("id:a.pdf.pdf") shouldBe "one"
        server.requests.single().header("Dropbox-API-Arg") shouldBe """{"path":"id:a.pdf"}"""

        read("id:a.pdf.pdf") shouldBe "one"
        server.requests shouldHaveSize 1
    }

    @Test
    fun `only the last book stays unless they are kept`() = runTest {
        answerDownload("one", rev = "1")
        read("id:a.pdf.pdf") shouldBe "one"
        answerDownload("two", rev = "1")
        read("id:b.pdf.pdf") shouldBe "two"
        saved shouldBe listOf("id_b_pdf.1.pdf")

        preferences.dropboxKeepBooks.set(true)
        answerDownload("one", rev = "1")
        read("id:a.pdf.pdf") shouldBe "one"
        answerDownload("three", rev = "1")
        read("id:c.pdf.pdf") shouldBe "three"
        shelf.getKeptSize() shouldBe 8

        shelf.deleteKeptBooks()
        shelf.getKeptSize() shouldBe 0
    }

    @Test
    fun `looking into a book leaves nothing behind`() = runTest {
        answerDownload("one", rev = "1")
        shelf.inspect("id:a.pdf.pdf") { file ->
            file.openInputStream().use { it.readBytes().decodeToString() }
        } shouldBe
            "one"
        saved shouldHaveSize 0
    }

    @Test
    fun `replaces a book that changed`() = runTest {
        answerDownload("one", rev = "1")
        read("id:a.pdf.pdf") shouldBe "one"

        answerListing(entry("2"))
        val _ = shelf.list()
        // Nothing answers now, so the old one has to do
        read("id:a.pdf.pdf") shouldBe "one"

        answerDownload("two", rev = "2")
        read("id:a.pdf.pdf") shouldBe "two"
        saved shouldHaveSize 1
    }

    @Test
    fun `leaves nothing behind when a download fails`() = runTest {
        shouldThrow<IOException> { shelf.open("id:a.pdf.pdf") }
        saved shouldHaveSize 0
    }

    @Test
    fun `logging out deletes the books on the device`() = runTest {
        answerDownload("one", rev = "1")
        read("id:a.pdf.pdf") shouldBe "one"
        shelf.logout()
        saved shouldHaveSize 0
    }
}
