package eu.kanade.tachiyomi.source.book.dropbox

import android.content.Context
import eu.kanade.tachiyomi.source.book.BookFile
import eu.kanade.tachiyomi.source.book.BookPreferences
import eu.kanade.tachiyomi.source.book.BookSource
import eu.kanade.tachiyomi.source.book.BookSources
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.util.system.NetworkState
import eu.kanade.tachiyomi.util.system.activeNetworkState
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import mihon.domain.source.interactor.UpdateMangaFromRemote
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.InMemoryPreferenceStore
import tachiyomi.core.common.preference.InMemoryPreferenceStore.InMemoryPreference
import tachiyomi.domain.download.service.DownloadPreferences
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.model.BookSourceIds
import java.io.File
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Instant

class DropboxSyncTest {

    private val books = listOf("a", "b", "c").map { BookFile("id:$it.epub", "$it.epub", 0, 1, "1") }
    private val kept = CopyOnWriteArrayList<String>()
    private val scope = CoroutineScope(Dispatchers.Default)
    private val disk = mockk<File> { every { usableSpace } returns Long.MAX_VALUE }
    private val context = mockk<Context> { every { filesDir } returns disk }

    private val shelf = mockk<DropboxBookShelf>(relaxed = true) {
        coEvery { list() } returns books
        coEvery { getAvailableFile(any()) } returns null
    }
    private val source = mockk<BookSource> {
        every { id } returns BookSourceIds.DROPBOX
        every { hasInfo(any()) } answers { firstArg<BookFile>().id in kept }
        coEvery { fetch(any()) } answers {
            val book = firstArg<BookFile>()
            kept += book.id
            SManga.create().apply {
                url = book.id
                title = book.name
                thumbnail_url = "file://${book.name}.jpg"
            }
        }
    }
    private val networkToLocalManga = mockk<NetworkToLocalManga> {
        coEvery { this@mockk.invoke(any<Manga>()) } answers { firstArg() }
    }
    private val updateMangaFromRemote = mockk<UpdateMangaFromRemote>(relaxed = true)
    private val preferences = BookPreferences(
        InMemoryPreferenceStore(sequenceOf(InMemoryPreference("__PRIVATE_dropbox_tokens", "tokens", ""))),
    )

    private val sync = DropboxSync(
        context = context,
        scope = scope,
        shelf = shelf,
        bookSources = mockk<BookSources> { every { all } returns listOf(source) },
        preferences = preferences,
        downloadPreferences = DownloadPreferences(InMemoryPreferenceStore()),
        networkToLocalManga = networkToLocalManga,
        updateMangaFromRemote = updateMangaFromRemote,
    )

    @BeforeEach
    fun connect() {
        mockkStatic(Context::activeNetworkState)
        setWifi(true)
    }

    @AfterEach
    fun disconnect() = unmockkStatic(Context::activeNetworkState)

    private fun setWifi(isWifi: Boolean) {
        every { context.activeNetworkState() } returns
            NetworkState(isConnected = true, isValidated = true, isWifi = isWifi)
    }

    private fun run(allowMobileData: Boolean = false) = runBlocking {
        sync.start(allowMobileData)
        scope.coroutineContext.job.children.forEach { it.join() }
        sync.state.first()
    }

    @Test
    fun `looks into the books that are new`() {
        kept += books[0].id
        run() shouldBe DropboxSync.State.Idle
        kept shouldContainExactlyInAnyOrder books.map { it.id }
        coVerify(exactly = 0) { val _ = source.fetch(books[0]) }
        coVerify(exactly = 0) { val _ = updateMangaFromRemote(any<BookSource>(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `waits for wifi unless told otherwise`() {
        setWifi(false)
        run() shouldBe DropboxSync.State.Paused(DropboxSync.Obstacle.MobileData, left = 3)
        kept shouldBe emptyList()
        run(allowMobileData = true) shouldBe DropboxSync.State.Idle
    }

    @Test
    fun `stops before the storage is full`() {
        every { disk.usableSpace } returns 1
        run() shouldBe DropboxSync.State.Paused(DropboxSync.Obstacle.Storage, left = 3)
    }

    @Test
    fun `goes on after a book that fails`() {
        coEvery { source.fetch(books[1]) } throws IOException("offline")
        run() shouldBe DropboxSync.State.Paused(DropboxSync.Obstacle.Unavailable, left = 1)
        kept shouldContainExactlyInAnyOrder listOf(books[0].id, books[2].id)
    }

    @Test
    fun `gives an entry in the library its cover`() {
        coEvery { networkToLocalManga(any<Manga>()) } answers {
            firstArg<Manga>().copy(favoriteAt = Instant.fromEpochMilliseconds(1), thumbnailUrl = null)
        }
        run() shouldBe DropboxSync.State.Idle
        coVerify(exactly = 3) { val _ = updateMangaFromRemote(any<BookSource>(), any(), true, any(), any(), any()) }
    }

    @Test
    fun `deletes the books on the device unless they are kept`() {
        run() shouldBe DropboxSync.State.Idle
        coVerify(exactly = 1) { shelf.deleteKeptBooks() }
    }

    @Test
    fun `fetches known books too when they are kept`() {
        kept += books.map { it.id }
        preferences.dropboxKeepBooks.set(true)
        run() shouldBe DropboxSync.State.Idle
        coVerify(exactly = 3) { val _ = source.fetch(any()) }
        coVerify(exactly = 0) { shelf.deleteKeptBooks() }
    }
}
