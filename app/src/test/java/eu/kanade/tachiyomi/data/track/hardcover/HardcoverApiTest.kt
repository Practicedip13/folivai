package eu.kanade.tachiyomi.data.track.hardcover

import eu.kanade.tachiyomi.data.database.models.Track
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.jupiter.api.Test
import java.io.IOException

class HardcoverApiTest {

    private val requests = mutableListOf<String>()
    private val responses = ArrayDeque<String>()

    private val client = OkHttpClient.Builder()
        .addInterceptor { chain ->
            requests += Buffer().also { chain.request().body!!.writeTo(it) }.readUtf8()
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("")
                .body(responses.removeFirst().toResponseBody())
                .build()
        }
        .build()

    private val api = HardcoverApi(Hardcover.ID, client, Interceptor { it.proceed(it.request()) })

    private fun libraryBook(status: Int, read: String?) = """
        {"data":{"me":[{"__typename":"users","user_books":[{"__typename":"user_books","id":9,"status_id":$status,
         "rating":4.5,"edition":{"__typename":"editions","pages":310},
         "book":{"__typename":"books","title":"Deep Work","slug":"deep-work","pages":296},
         "user_book_reads":[${read.orEmpty()}]}]}]}}
    """

    private val activeRead = """
        {"__typename":"user_book_reads","id":5,"progress_pages":120,"started_at":"2026-03-04","finished_at":null,
         "edition":null}
    """

    private fun track() = Track.create(Hardcover.ID).apply { title = "" }

    @Test
    fun `lists what was found in the order of the search`() = runTest {
        responses += """{"data":{"search":{"__typename":"SearchOutput","error":null,"ids":[2,1,3]}}}"""
        responses += """
            {"data":{"books":[
              {"__typename":"books","id":1,"title":"One","slug":"one","pages":null,"description":null,
               "release_year":null,"image":null,"contributions":[]},
              {"__typename":"books","id":2,"title":"Two","slug":"two","pages":250,"description":"About two",
               "release_year":2016,"image":{"__typename":"images","url":"https://example.org/2.jpg"},
               "contributions":[
                 {"__typename":"contributions","contribution":null,"author":{"__typename":"authors","name":"A"}},
                 {"__typename":"contributions","contribution":"Narrator",
                  "author":{"__typename":"authors","name":"N"}}]}
            ]}}
        """

        val books = api.search("two")

        books.map { it.title } shouldBe listOf("Two", "One")
        with(books.first()) {
            remote_id shouldBe 2
            total_chapters shouldBe 250
            authors shouldBe listOf("A")
            tracking_url shouldBe "https://hardcover.app/books/two"
        }
        requests[0] shouldContain "\"query\":\"two\""
        requests[1] shouldContain "[2,1,3]"
    }

    @Test
    fun `reads a book in the library`() = runTest {
        responses += libraryBook(status = 2, read = activeRead)
        val track = track().also { api.findLibraryBook(7)!!.copyTo(it) }

        track.library_id shouldBe 9
        track.status shouldBe Hardcover.READING
        track.score shouldBe 4.5
        track.last_chapter_read shouldBe 120.0
        track.total_chapters shouldBe 310
        HardcoverBook.toDate(track.started_reading_date) shouldBe "2026-03-04"
        track.finished_reading_date shouldBe 0
    }

    @Test
    fun `counts a finished book as read to the end`() = runTest {
        responses += libraryBook(status = 3, read = null)
        val track = track().also { api.findLibraryBook(7)!!.copyTo(it) }
        track.last_chapter_read shouldBe 310.0
    }

    @Test
    fun `a book that is not in the library is none`() = runTest {
        responses += """{"data":{"me":[{"__typename":"users","user_books":[]}]}}"""
        api.findLibraryBook(7) shouldBe null
    }

    @Test
    fun `clears a rating and a date by sending null`() = runTest {
        responses += """{"data":{"update_user_book":{"__typename":"UserBookIdType","id":9,"error":null}}}"""
        responses += """{"data":{"update_user_book_read":{"__typename":"UserBookReadIdType","id":5,"error":null}}}"""
        api.updateBook(9, Hardcover.READING, rating = null)
        api.updateRead(5, 121, startedAt = null, finishedAt = null)

        requests[0] shouldContain "\"rating\":null"
        requests[1] shouldContain "\"progress_pages\":121"
        requests[1] shouldContain "\"started_at\":null"
    }

    @Test
    fun `fails when hardcover refuses a change`() = runTest {
        responses += """{"data":{"update_user_book":{"__typename":"UserBookIdType","id":null,"error":"No"}}}"""
        shouldThrow<IOException> { api.updateBook(9, Hardcover.READING, 4.0) }.message shouldBe "Hardcover: No"

        responses += """{"errors":[{"message":"scope missing"}]}"""
        shouldThrow<IOException> { api.updateBook(9, Hardcover.READING, 4.0) }
    }
}
