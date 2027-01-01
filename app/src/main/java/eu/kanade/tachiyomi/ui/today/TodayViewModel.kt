package eu.kanade.tachiyomi.ui.today

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import eu.kanade.tachiyomi.source.book.paper.PaperBookSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.service.textProgress
import tachiyomi.domain.highlight.interactor.GetHighlights
import tachiyomi.domain.highlight.model.HighlightWithBook
import tachiyomi.domain.history.interactor.GetHistory
import tachiyomi.domain.history.interactor.GetNextChapters
import tachiyomi.domain.history.model.HistoryWithRelations
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.ContentType
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaCover
import tachiyomi.domain.manga.model.asMangaCover
import tachiyomi.domain.reading.interactor.GetPaperBookPages
import tachiyomi.domain.reading.interactor.GetReadingActivity
import tachiyomi.domain.reading.interactor.TimePaperBook
import tachiyomi.domain.reading.model.PaperPages
import tachiyomi.domain.reading.model.PaperSession
import tachiyomi.domain.reading.model.ReadingActivity
import tachiyomi.domain.reading.service.ReadingPreferences
import tachiyomi.domain.source.model.BookSourceIds
import kotlin.time.Duration.Companion.seconds

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class TodayViewModel(
    getHistory: GetHistory,
    getLibraryManga: GetLibraryManga,
    getReadingActivity: GetReadingActivity,
    getHighlights: GetHighlights,
    getPaperBookPages: GetPaperBookPages,
    timePaperBook: TimePaperBook,
    private val getManga: GetManga,
    private val getNextChapters: GetNextChapters,
    private val getChaptersByMangaId: GetChaptersByMangaId,
    private val readingPreferences: ReadingPreferences,
) : ViewModel() {

    private val library: Flow<List<LibraryManga>> = getLibraryManga.subscribe()

    /** Follows the library too, as progress is saved after the history of a chapter that was closed. */
    private val inProgress: Flow<List<InProgress>> = combine(
        getHistory.subscribe("").map { it.take(MAX_HISTORY) }.distinctUntilChanged(),
        library,
        getPaperBookPages.subscribe(),
    ) { history, _, pageCounts -> history to pageCounts }
        // Not mapLatest: changes that keep coming, as in a library update, would keep the list from ever being finished
        .conflate()
        .map { (history, pageCounts) ->
            history.mapNotNull { getProgress(it, pageCounts[it.mangaId]) }.take(MAX_IN_PROGRESS)
        }

    private val unread: Flow<List<Manga>> = library.map { entries ->
        entries.distinctBy { it.id }
            .filter { it.lastRead == null && it.unreadCount > 0 }
            .map { it.manga }
            .sortedByDescending { it.favoriteAt }
            .take(MAX_UNREAD)
    }

    val state: StateFlow<State> = combine(
        inProgress,
        unread,
        getReadingActivity.subscribe(),
        getHighlights.subscribeAll(),
        timePaperBook.subscribe(),
    ) { inProgress, unread, activity, highlights, paperSession ->
        State(
            isLoading = false,
            inProgress = inProgress,
            unread = unread,
            activity = activity,
            // A different one each day, the same one all day
            highlight = highlights.takeIf { it.isNotEmpty() }
                ?.let { it[Math.floorMod(activity.today.toEpochDays(), it.size.toLong()).toInt()] },
            paperSession = paperSession,
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), State())

    fun setDailyGoal(minutes: Int) {
        readingPreferences.dailyGoalMinutes.set(minutes)
    }

    private suspend fun getProgress(history: HistoryWithRelations, userPageCount: Int?): InProgress? {
        val manga = getManga.await(history.mangaId) ?: return null
        val next = getNextChapters.await(manga.id, history.chapterId).firstOrNull() ?: return null
        val chapters = getChaptersByMangaId.await(manga.id, applyScanlatorFilter = true)
        return InProgress(
            mangaId = manga.id,
            chapterId = next.id,
            title = manga.title,
            author = manga.author,
            cover = manga.asMangaCover(),
            contentType = manga.contentType,
            position = getPosition(manga, next, chapters, userPageCount),
            fraction = if (manga.contentType.isText) {
                chapters.textProgress().toFloat()
            } else {
                chapters.count { it.read }.toFloat() / chapters.size
            },
        )
    }

    private fun getPosition(
        manga: Manga,
        next: Chapter,
        chapters: List<Chapter>,
        userPageCount: Int?,
    ): InProgress.Position {
        val pageCount = if (manga.source == BookSourceIds.PAPER) {
            userPageCount ?: PaperBookSource.pagesOf(manga.memo)
        } else {
            null
        }
        return when {
            pageCount != null -> InProgress.Position.Page(PaperPages.at(next.lastPageRead, pageCount), pageCount)
            // A book in one file has no chapters worth naming
            manga.contentType.isText && chapters.size == 1 ->
                InProgress.Position.Percent((chapters.textProgress() * 100).toInt())
            else -> InProgress.Position.Named(next.name, left = chapters.count { !it.read })
        }
    }

    @Immutable
    data class InProgress(
        val mangaId: Long,
        val chapterId: Long,
        val title: String,
        val author: String?,
        val cover: MangaCover,
        val contentType: ContentType,
        val position: Position,
        val fraction: Float,
    ) {
        sealed interface Position {
            data class Page(val page: Int, val pageCount: Int) : Position
            data class Percent(val percent: Int) : Position
            data class Named(val name: String, val left: Int) : Position
        }
    }

    @Immutable
    data class State(
        val isLoading: Boolean = true,
        val inProgress: List<InProgress> = emptyList(),
        val unread: List<Manga> = emptyList(),
        val activity: ReadingActivity? = null,
        val highlight: HighlightWithBook? = null,
        val paperSession: PaperSession? = null,
    ) {
        val isEmpty: Boolean get() = inProgress.isEmpty() && unread.isEmpty()
    }

    private companion object {
        const val MAX_HISTORY = 16
        const val MAX_IN_PROGRESS = 9
        const val MAX_UNREAD = 12
    }
}
