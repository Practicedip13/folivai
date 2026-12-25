package eu.kanade.tachiyomi.data.track.hardcover

import android.os.SystemClock
import eu.kanade.domain.track.service.TrackPreferences
import eu.kanade.tachiyomi.FakeServer
import eu.kanade.tachiyomi.data.database.models.Track
import eu.kanade.tachiyomi.data.track.TrackerDependencies
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.InMemoryPreferenceStore
import tachiyomi.core.common.preference.InMemoryPreferenceStore.InMemoryPreference

class HardcoverTest {

    private val server = FakeServer()

    @BeforeEach
    fun setUp() {
        // For the rate limit
        mockkStatic(SystemClock::class)
        every { SystemClock.elapsedRealtime() } answers { System.nanoTime() / 1_000_000 }
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(SystemClock::class)
        server.close()
    }

    private val hardcover = run {
        val token = InMemoryPreference("__PRIVATE_track_token_${Hardcover.ID}", FakeServer.TOKENS, "")
        val dependencies = TrackerDependencies(
            context = mockk(),
            trackPreferences = TrackPreferences(InMemoryPreferenceStore(sequenceOf(token))),
            networkHelper = lazyOf(server.networkHelper),
            addTracks = lazyOf(mockk()),
            upsertTrack = lazyOf(mockk()),
        )
        Hardcover(dependencies, Json { ignoreUnknownKeys = true })
    }

    private fun answerBook(status: Long, read: String? = null) = server.answer(
        """
        {"data":{"me":[{"__typename":"users","user_books":[{"__typename":"user_books","id":9,"status_id":$status,
         "rating":null,"edition":null,
         "book":{"__typename":"books","title":"Deep Work","slug":"deep-work","pages":300},
         "user_book_reads":[${read.orEmpty()}]}]}]}}
        """,
    )

    private fun read(pages: Int, finished: String? = null) =
        """{"__typename":"user_book_reads","id":5,"progress_pages":$pages,"started_at":"2026-03-04",
            "finished_at":${finished?.let { "\"$it\"" }},"edition":null}"""

    private fun answerChange(name: String, type: String) =
        server.answer("""{"data":{"$name":{"__typename":"$type","id":5,"error":null}}}""")

    private fun operations() = server.requests.map {
        Regex("\"operationName\":\"Hardcover(\\w+)\"").find(it.body)!!.groupValues[1]
    }

    private fun track(status: Long, pages: Double) = Track.create(Hardcover.ID).apply {
        title = "Deep Work"
        remote_id = 7
        this.status = status
        last_chapter_read = pages
        total_chapters = 300
    }

    @Test
    fun `saves the page of the read in progress`() = runTest {
        answerBook(Hardcover.READING, read(100))
        answerChange("update_user_book_read", "UserBookReadIdType")

        val track = track(Hardcover.READING, pages = 126.0)
        hardcover.update(track, didReadChapter = true).status shouldBe Hardcover.READING

        operations() shouldBe listOf("GetLibraryBook", "UpdateRead")
        server.requests[1].body shouldContain "\"progress_pages\":126"
        server.requests.last().header("Authorization") shouldBe "Bearer access"
    }

    @Test
    fun `starts reading a book that was planned`() = runTest {
        answerBook(Hardcover.PLAN_TO_READ)
        answerChange("update_user_book", "UserBookIdType")
        answerBook(Hardcover.READING, read(0))
        answerChange("update_user_book_read", "UserBookReadIdType")

        val track = track(Hardcover.PLAN_TO_READ, pages = 3.0)
        hardcover.update(track, didReadChapter = true).status shouldBe Hardcover.READING

        operations() shouldBe listOf("GetLibraryBook", "UpdateBook", "GetLibraryBook", "UpdateRead")
        server.requests[1].body shouldContain "\"status_id\":2"
        // Taken from hardcover, not cleared there
        server.requests[3].body shouldContain "\"started_at\":\"2026-03-04\""
    }

    @Test
    fun `finishes a book on its last page`() = runTest {
        answerBook(Hardcover.READING, read(250))
        answerChange("update_user_book", "UserBookIdType")
        answerBook(Hardcover.COMPLETED, read(250, finished = "2026-04-01"))
        answerChange("update_user_book_read", "UserBookReadIdType")

        val track = track(Hardcover.READING, pages = 300.0)
        hardcover.update(track, didReadChapter = true).status shouldBe Hardcover.COMPLETED

        server.requests[1].body shouldContain "\"status_id\":3"
        server.requests[3].body shouldContain "\"progress_pages\":300"
    }

    @Test
    fun `starts a new read instead of changing a finished one`() = runTest {
        answerBook(Hardcover.READING, read(300, finished = "2025-01-01"))
        answerChange("insert_user_book_read", "UserBookReadIdType")

        val _ = hardcover.update(track(Hardcover.READING, pages = 10.0), didReadChapter = true)
        operations() shouldBe listOf("GetLibraryBook", "AddRead")
    }

    @Test
    fun `sends nothing when nothing changed`() = runTest {
        answerBook(Hardcover.READING, read(100))
        val track = track(Hardcover.READING, pages = 0.0)
        val _ = hardcover.refresh(track)
        track.last_chapter_read shouldBe 100.0

        answerBook(Hardcover.READING, read(100))
        val _ = hardcover.update(track, didReadChapter = false)
        server.requests shouldHaveSize 2
    }

    @Test
    fun `adds a book that is not in the library yet`() = runTest {
        server.answer("""{"data":{"me":[{"__typename":"users","user_books":[]}]}}""")
        answerChange("insert_user_book", "UserBookIdType")
        answerBook(Hardcover.READING, read(0))

        val track = hardcover.bind(track(Hardcover.PLAN_TO_READ, pages = 0.0), hasReadChapters = true)
        track.status shouldBe Hardcover.READING
        track.library_id shouldBe 9
        operations() shouldBe listOf("GetLibraryBook", "AddBook", "GetLibraryBook")
    }
}
