package eu.kanade.tachiyomi.ui.paper

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactoryKey
import eu.kanade.domain.source.interactor.GetIncognitoState
import eu.kanade.domain.track.interactor.TrackChapter
import eu.kanade.domain.track.service.TrackPreferences
import eu.kanade.tachiyomi.source.book.paper.PaperBookSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import mihon.core.metro.AppCoroutineScope
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.chapter.interactor.UpdateChapter
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.model.ChapterUpdate
import tachiyomi.domain.highlight.interactor.SaveHighlight
import tachiyomi.domain.highlight.model.Highlight
import tachiyomi.domain.highlight.model.HighlightColor
import tachiyomi.domain.history.interactor.UpsertHistory
import tachiyomi.domain.history.model.HistoryUpdate
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaCover
import tachiyomi.domain.manga.model.asMangaCover
import tachiyomi.domain.reading.interactor.GetPaperBookPages
import tachiyomi.domain.reading.interactor.SetPaperBookPages
import tachiyomi.domain.reading.interactor.TimePaperBook
import tachiyomi.domain.reading.model.PaperPages
import tachiyomi.domain.reading.model.PaperSession
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes

@AssistedInject
class PaperReadingViewModel(
    @Assisted savedState: SavedStateHandle,
    @AppCoroutineScope private val appScope: CoroutineScope,
    private val context: Context,
    private val getManga: GetManga,
    private val getChaptersByMangaId: GetChaptersByMangaId,
    private val getIncognitoState: GetIncognitoState,
    private val getPaperBookPages: GetPaperBookPages,
    private val setPaperBookPages: SetPaperBookPages,
    private val timePaperBook: TimePaperBook,
    private val updateChapter: UpdateChapter,
    private val upsertHistory: UpsertHistory,
    private val saveHighlight: SaveHighlight,
    private val trackChapter: TrackChapter,
    private val trackPreferences: TrackPreferences,
) : ViewModel() {

    @AssistedFactory
    @ViewModelAssistedFactoryKey(PaperReadingViewModel::class)
    @ContributesIntoMap(AppScope::class)
    fun interface Factory : ViewModelAssistedFactory {
        override fun create(extras: CreationExtras): PaperReadingViewModel = create(extras.createSavedStateHandle())

        fun create(@Assisted savedState: SavedStateHandle): PaperReadingViewModel
    }

    val state: StateFlow<State>
        field = MutableStateFlow(State())

    private val mangaId = savedState.get<Long>("manga") ?: -1L

    private var manga: Manga? = null
    private var chapter: Chapter? = null

    init {
        viewModelScope.launch {
            val book = getManga.await(mangaId)
            val copy = getChaptersByMangaId.await(mangaId).firstOrNull()
            if (book == null || copy == null) {
                state.update { it.copy(isDone = true) }
                return@launch
            }
            manga = book
            chapter = copy
            val pageCount = getPaperBookPages.await(mangaId) ?: PaperBookSource.pagesOf(book.memo)
            state.update {
                it.copy(
                    title = book.title,
                    author = book.author,
                    cover = book.asMangaCover(),
                    pageCount = pageCount,
                    startPage = if (copy.read || pageCount == null) 0 else PaperPages.at(copy.lastPageRead, pageCount),
                    isLoading = false,
                )
            }
            timePaperBook.subscribe().collect { session ->
                state.update { it.copy(session = session?.takeIf { session.mangaId == mangaId }) }
            }
        }
    }

    fun toggleTimer() {
        val book = manga ?: return
        val now = Clock.System.now()
        if (state.value.session?.isRunning == true) {
            timePaperBook.pause(now)
            return
        }
        appScope.launch {
            // Only one book is read at a time, so what the timer has for another one is kept as read
            val previous = timePaperBook.start(mangaId, now) ?: return@launch
            if (getIncognitoState.await(book.source)) return@launch
            val previousCopy = getChaptersByMangaId.await(previous.mangaId).firstOrNull() ?: return@launch
            upsertHistory.await(HistoryUpdate(previousCopy.id, now, previous.elapsed(now).inWholeMilliseconds))
        }
    }

    fun showDialog(dialog: Dialog?) {
        state.update { it.copy(dialog = dialog) }
    }

    fun setPageCount(pageCount: Int) {
        state.update { it.copy(pageCount = pageCount, startPage = it.startPage.coerceAtMost(pageCount)) }
        appScope.launch { setPaperBookPages.await(mangaId, pageCount) }
    }

    /** Ends the session on [page], after [minutes] of reading. */
    fun finish(page: Int, minutes: Int) {
        val book = manga ?: return
        val copy = chapter ?: return
        val pageCount = state.value.pageCount
        val now = Clock.System.now()
        timePaperBook.clear(mangaId)
        appScope.launch {
            if (pageCount != null) {
                updateChapter.await(
                    ChapterUpdate(copy.id) {
                        read = page >= pageCount
                        lastPageRead = PaperPages.progressOf(page, pageCount)
                    },
                )
            }
            if (getIncognitoState.await(book.source)) return@launch
            upsertHistory.await(HistoryUpdate(copy.id, now, minutes.minutes.inWholeMilliseconds))
            if (trackPreferences.autoUpdateTrack.get()) trackChapter.awaitBookProgress(context, mangaId)
        }
        state.update { it.copy(isDone = true) }
    }

    fun discardSession() {
        timePaperBook.clear(mangaId)
        state.update { it.copy(dialog = null) }
    }

    fun saveQuote(quote: String, note: String, page: Int?) {
        val copy = chapter ?: return
        val pageCount = state.value.pageCount
        val hasPosition = page != null && pageCount != null
        val highlight = Highlight(
            id = -1L,
            mangaId = mangaId,
            chapterId = copy.id,
            range = null,
            progress = if (hasPosition) PaperPages.progressOf(page, pageCount) else copy.lastPageRead,
            quote = quote.trim(),
            note = note.trim(),
            color = HighlightColor.Amber,
            createdAt = Clock.System.now(),
        )
        appScope.launch { saveHighlight.await(highlight) }
        state.update { it.copy(dialog = null) }
    }

    enum class Dialog { Finish, PageCount, Quote, Discard }

    /** @param startPage where the book was left, which is where a session starts. */
    @Immutable
    data class State(
        val title: String = "",
        val author: String? = null,
        val cover: MangaCover? = null,
        val pageCount: Int? = null,
        val startPage: Int = 0,
        val session: PaperSession? = null,
        val dialog: Dialog? = null,
        val isLoading: Boolean = true,
        val isDone: Boolean = false,
    )
}
