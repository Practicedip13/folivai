package eu.kanade.tachiyomi.source.book.shelf

import android.content.Context
import android.net.Uri
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.domain.chapter.interactor.SyncChaptersWithSource
import eu.kanade.domain.manga.interactor.UpdateManga
import eu.kanade.tachiyomi.source.book.BookSources
import eu.kanade.tachiyomi.source.book.paper.OpenLibrary
import eu.kanade.tachiyomi.source.book.paper.OpenLibraryBook
import eu.kanade.tachiyomi.source.book.paper.PaperBookSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import logcat.LogPriority
import mihon.core.metro.AppCoroutineScope
import mihon.domain.manga.model.toDomainManga
import okio.IOException
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.chapter.interactor.UpdateChapter
import tachiyomi.domain.chapter.model.ChapterUpdate
import tachiyomi.domain.history.interactor.UpsertHistory
import tachiyomi.domain.history.model.HistoryUpdate
import tachiyomi.domain.manga.interactor.GetFavorites
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.interactor.UpdateMangaNotes
import tachiyomi.domain.manga.model.ContentType
import tachiyomi.domain.manga.model.ContentType.Companion.TEXT_PROGRESS_MAX
import tachiyomi.domain.reading.interactor.SetPaperBookPages
import tachiyomi.domain.reading.interactor.SetRating
import kotlin.math.roundToInt
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds

/** Adds the books of a list from Goodreads or StoryGraph to the library, as paper books. */
@Inject
@SingleIn(AppScope::class)
class ImportBookList(
    private val context: Context,
    @AppCoroutineScope private val scope: CoroutineScope,
    private val openLibrary: OpenLibrary,
    private val bookSources: BookSources,
    private val getFavorites: GetFavorites,
    private val networkToLocalManga: NetworkToLocalManga,
    private val syncChaptersWithSource: SyncChaptersWithSource,
    private val updateManga: UpdateManga,
    private val updateMangaNotes: UpdateMangaNotes,
    private val setPaperBookPages: SetPaperBookPages,
    private val setRating: SetRating,
    private val getChaptersByMangaId: GetChaptersByMangaId,
    private val updateChapter: UpdateChapter,
    private val upsertHistory: UpsertHistory,
) {
    val state: StateFlow<State>
        field = MutableStateFlow<State>(State.Idle)

    fun start(file: Uri) {
        if (state.value is State.Running) return
        state.value = State.Running(0, 0)
        scope.launch {
            state.value = try {
                import(file)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                logcat(LogPriority.ERROR, e) { "Can't reach the catalogue" }
                State.Offline
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e) { "Can't import the list of books" }
                State.Unreadable
            }
        }
    }

    private suspend fun import(file: Uri): State {
        val books = withContext(Dispatchers.IO) {
            context.contentResolver.openInputStream(file)?.use { it.reader().readText() }?.let(BookListCsv::parse)
        } ?: return State.Unreadable

        val owned = getFavorites.await()
            .filter { it.contentType == ContentType.Book }
            .mapTo(mutableListOf()) { BookKey(it.title, it.author) }
        val missing = books.filter { book ->
            val key = BookKey(book.title, book.author)
            owned.none(key::isSameBook).also { isMissing -> if (isMissing) owned.add(key) }
        }
        state.value = State.Running(0, missing.size)

        val source = bookSources.all.filterIsInstance<PaperBookSource>().single()
        missing.chunked(BATCH_SIZE).forEach { batch ->
            val found = findByIsbn(batch)
            batch.forEach { book ->
                add(book, found[book.isbn] ?: findByTitle(book), source)
                state.update { if (it is State.Running) it.copy(done = it.done + 1) else it }
            }
        }
        return State.Done(added = missing.size, skipped = books.size - missing.size)
    }

    private suspend fun findByIsbn(books: List<ListedBook>): Map<String, OpenLibraryBook> {
        val isbns = books.mapNotNull { it.isbn }
        if (isbns.isEmpty()) return emptyMap()
        return orNull { openLibrary.findByIsbn(isbns) }.orEmpty()
    }

    private suspend fun findByTitle(book: ListedBook): OpenLibraryBook? {
        // What the catalogue asks of apps that make many requests
        delay(1.seconds)
        val title = book.title.withoutAdditions()
        return orNull { openLibrary.search("$title ${book.author.orEmpty()}", null, page = 1) }
            ?.docs
            ?.firstOrNull { BookKey(it.title, null).isSameBook(BookKey(book.title, null)) }
    }

    /** A book that the catalogue can't look up is still added, with what the list says of it. */
    private suspend fun <T> orNull(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: IOException) {
        throw e
    } catch (e: Exception) {
        logcat(LogPriority.WARN, e)
        null
    }

    private suspend fun add(book: ListedBook, found: OpenLibraryBook?, source: PaperBookSource) {
        val listed = source.createFrom(book, found)
        val entry = networkToLocalManga(listed.toDomainManga(source.id))
        // The rest of the details is fetched when the book is opened
        val _ = syncChaptersWithSource.await(listOf(source.createCopy(listed)), entry, source)
        book.pages?.let { setPaperBookPages.await(entry.id, it) }
        // StoryGraph rates in quarters
        book.stars?.let { setRating.await(entry.id, (it * 2).roundToInt().coerceIn(1, MAX_HALF_STARS)) }
        book.review?.let { if (entry.notes.isEmpty()) updateMangaNotes(entry.id, it) }

        val copy = getChaptersByMangaId.await(entry.id).firstOrNull()
        if (copy != null && !copy.read) {
            val timeZone = TimeZone.currentSystemDefault()
            when (book.shelf) {
                ListedBook.Shelf.Read -> {
                    updateChapter.await(
                        ChapterUpdate(copy.id) {
                            read = true
                            lastPageRead = TEXT_PROGRESS_MAX
                        },
                    )
                    book.readOn?.let {
                        upsertHistory.await(HistoryUpdate(copy.id, it.atTime(12, 0).toInstant(timeZone), 0))
                    }
                }
                ListedBook.Shelf.Reading -> upsertHistory.await(HistoryUpdate(copy.id, Clock.System.now(), 0))
                ListedBook.Shelf.ToRead -> Unit
            }
        }
        updateManga.awaitUpdateFavorite(entry.id, true)
    }

    sealed interface State {
        data object Idle : State
        data class Running(val done: Int, val total: Int) : State
        data class Done(val added: Int, val skipped: Int) : State
        data object Unreadable : State

        /** The books that were added by then stay, and the next import goes on with the others. */
        data object Offline : State
    }

    private companion object {
        const val BATCH_SIZE = 30
        const val MAX_HALF_STARS = 10
    }
}
