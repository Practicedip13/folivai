package eu.kanade.tachiyomi.source.book.dropbox

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.source.book.BookFile
import eu.kanade.tachiyomi.source.book.BookPreferences
import eu.kanade.tachiyomi.source.book.BookSource
import eu.kanade.tachiyomi.source.book.BookSources
import eu.kanade.tachiyomi.util.lang.compareToCaseInsensitiveNaturalOrder
import eu.kanade.tachiyomi.util.system.activeNetworkState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapMerge
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import logcat.LogPriority
import mihon.core.metro.AppCoroutineScope
import mihon.domain.manga.model.toDomainManga
import mihon.domain.source.interactor.UpdateMangaFromRemote
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.download.service.DownloadPreferences
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.source.model.BookSourceIds

/** Looks into every book in Dropbox for its title and cover, and keeps the books too if the user wants that. */
@Inject
@SingleIn(AppScope::class)
class DropboxSync(
    private val context: Context,
    @AppCoroutineScope private val scope: CoroutineScope,
    private val shelf: DropboxBookShelf,
    private val bookSources: BookSources,
    private val preferences: BookPreferences,
    private val downloadPreferences: DownloadPreferences,
    private val networkToLocalManga: NetworkToLocalManga,
    private val updateMangaFromRemote: UpdateMangaFromRemote,
) {
    val state: StateFlow<State>
        field = MutableStateFlow<State>(State.Idle)

    private val source by lazy {
        bookSources.all.filterIsInstance<BookSource>().single { it.id == BookSourceIds.DROPBOX }
    }

    private var job: Job? = null
    private var syncedFolder: String? = null

    /** Goes on where an earlier sync stopped. Does nothing if one is running for the folder that is chosen now. */
    fun start(allowMobileData: Boolean = false) {
        if (preferences.dropboxTokens.get().isEmpty()) return
        val folder = preferences.dropboxFolder.get()
        val current = job?.takeIf { it.isActive }
        if (current != null && folder == syncedFolder) return
        syncedFolder = folder
        job = scope.launch(Dispatchers.IO) {
            current?.cancelAndJoin()
            state.value = try {
                sync(allowMobileData)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The page that lists the books tells the user what is wrong
                logcat(LogPriority.WARN, e) { "Can't list the books in Dropbox" }
                State.Idle
            }
        }
    }

    suspend fun stop() {
        job?.cancelAndJoin()
        state.value = State.Idle
    }

    private suspend fun sync(allowMobileData: Boolean): State {
        val keepsBooks = preferences.dropboxKeepBooks.get()
        if (!keepsBooks) shelf.deleteKeptBooks()
        val missing = shelf.list()
            .filterNot { source.hasInfo(it) && (!keepsBooks || shelf.getAvailableFile(it) != null) }
            .sortedWith { a, b -> a.name.compareToCaseInsensitiveNaturalOrder(b.name) }
        if (missing.isEmpty()) return State.Idle

        var fetched = 0
        state.value = State.Running(fetched, missing.size)
        val obstacle = missing.asFlow()
            .flatMapMerge(PARALLEL_BOOKS) { book ->
                flow { emit(findObstacle(book, allowMobileData) ?: fetch(book)) }
            }
            .onEach { result ->
                if (result == null) state.value = State.Running(++fetched, missing.size)
            }
            .firstOrNull { it != null && it != Obstacle.Unavailable }

        val left = missing.size - fetched
        return if (left == 0) State.Idle else State.Paused(obstacle ?: Obstacle.Unavailable, left)
    }

    private fun findObstacle(book: BookFile, allowMobileData: Boolean): Obstacle? = when {
        !allowMobileData && downloadPreferences.downloadOnlyOverWifi.get() && !context.activeNetworkState().isWifi ->
            Obstacle.MobileData
        context.filesDir.usableSpace < book.size + SPACE_TO_LEAVE -> Obstacle.Storage
        else -> null
    }

    private suspend fun fetch(book: BookFile): Obstacle? = try {
        val entry = source.fetch(book)
        val manga = networkToLocalManga(entry.toDomainManga(source.id))
        // An entry in the library keeps the cover it was added with
        if (entry.thumbnail_url != null && manga.thumbnailUrl != entry.thumbnail_url) {
            val _ = updateMangaFromRemote(source, manga, updateDetails = true)
        }
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logcat(LogPriority.WARN, e) { "Can't fetch a book from Dropbox" }
        Obstacle.Unavailable
    }

    sealed interface State {
        data object Idle : State
        data class Running(val done: Int, val total: Int) : State
        data class Paused(val obstacle: Obstacle, val left: Int) : State
    }

    enum class Obstacle { MobileData, Storage, Unavailable }

    private companion object {
        const val PARALLEL_BOOKS = 3
        const val SPACE_TO_LEAVE = 500L * 1024 * 1024
    }
}
