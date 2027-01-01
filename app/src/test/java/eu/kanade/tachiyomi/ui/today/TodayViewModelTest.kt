package eu.kanade.tachiyomi.ui.today

import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.history.interactor.GetNextChapters
import tachiyomi.domain.history.model.HistoryWithRelations
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.repository.MangaRepository
import tachiyomi.domain.reading.model.ReadingActivity
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class TodayViewModelTest {

    @BeforeEach
    fun setUp() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    /** As when a library update saves one title after another. */
    @Test
    fun `no title disappears while the library changes`() = runBlocking<Unit> {
        val library = MutableStateFlow(emptyList<LibraryManga>())
        val isLookingUp = CompletableDeferred<Unit>()
        val lookUpMayEnd = CompletableDeferred<Unit>()
        var lookUps = 0

        val chapters = mockk<ChapterRepository> {
            coEvery { getChapterByMangaId(any(), any()) } coAnswers {
                // The library changes in the middle of looking up the second title
                if (++lookUps == 3) {
                    val _ = isLookingUp.complete(Unit)
                    lookUpMayEnd.await()
                } else if (lookUps > 3) {
                    delay(50.milliseconds)
                }
                val mangaId = firstArg<Long>()
                listOf(Chapter.create().copy(id = mangaId, mangaId = mangaId, name = "Chapter $mangaId"))
            }
        }
        val mangas = mockk<MangaRepository> {
            coEvery { getMangaById(any()) } answers { Manga.create().copy(id = firstArg(), title = "A title") }
        }
        val getChapters = GetChaptersByMangaId(chapters)
        val getManga = GetManga(mangas)
        val viewModel = TodayViewModel(
            getHistory = mockk { every { subscribe(any()) } returns flowOf(listOf(historyOf(1), historyOf(2))) },
            getLibraryManga = mockk { every { subscribe() } returns library },
            getReadingActivity = mockk { every { subscribe() } returns flowOf(mockk<ReadingActivity>(relaxed = true)) },
            getHighlights = mockk { every { subscribeAll() } returns flowOf(emptyList()) },
            getPaperBookPages = mockk { every { subscribe() } returns flowOf(emptyMap()) },
            timePaperBook = mockk { every { subscribe() } returns flowOf(null) },
            getManga = getManga,
            getNextChapters = GetNextChapters(getChapters, getManga, mockk()),
            getChaptersByMangaId = getChapters,
            readingPreferences = mockk(),
        )

        val shown = mutableListOf<List<Long>>()
        withTimeout(10.seconds) {
            val collecting = launch(Dispatchers.Unconfined) {
                viewModel.state.filterNot { it.isLoading }
                    .collect { state -> shown += state.inProgress.map { it.mangaId } }
            }
            isLookingUp.await()
            library.value = listOf(mockk(relaxed = true))
            delay(300.milliseconds)
            val _ = lookUpMayEnd.complete(Unit)
            val _ = viewModel.state.first { it.inProgress.size == 2 }
            delay(300.milliseconds)
            collecting.cancel()
        }
        shown.distinct() shouldBe listOf(listOf(1L, 2L))
    }

    private fun historyOf(id: Long) = mockk<HistoryWithRelations> {
        every { mangaId } returns id
        every { chapterId } returns id
    }
}
