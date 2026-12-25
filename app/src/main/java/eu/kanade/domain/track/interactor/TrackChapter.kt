package eu.kanade.domain.track.interactor

import android.content.Context
import dev.zacsweers.metro.Inject
import eu.kanade.domain.track.model.toDbTrack
import eu.kanade.domain.track.model.toDomainTrack
import eu.kanade.domain.track.service.DelayedTrackingUpdateWorker
import eu.kanade.domain.track.store.DelayedTrackingStore
import eu.kanade.tachiyomi.data.track.TrackerManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.chapter.service.pagesRead
import tachiyomi.domain.chapter.service.textProgress
import tachiyomi.domain.track.interactor.GetTracks
import tachiyomi.domain.track.interactor.UpsertTrack

@Inject
class TrackChapter(
    private val getTracks: GetTracks,
    private val trackerManager: TrackerManager,
    private val upsertTrack: UpsertTrack,
    private val delayedTrackingStore: DelayedTrackingStore,
    private val getChaptersByMangaId: GetChaptersByMangaId,
) {

    suspend fun await(context: Context, mangaId: Long, chapterNumber: Double, setupJobOnFailure: Boolean = true) {
        coroutineScope {
            val tracks = getTracks.await(mangaId)
            if (tracks.isEmpty()) return@coroutineScope

            tracks.mapNotNull { track ->
                val service = trackerManager.get(track.trackerId)
                if (
                    service == null || !service.isLoggedIn || service.tracksPages ||
                    chapterNumber <= track.lastChapterRead
                ) {
                    return@mapNotNull null
                }

                async {
                    runCatching {
                        try {
                            val updatedTrack = service.refresh(track.toDbTrack())
                                .toDomainTrack(idRequired = true)!!
                                .copy(lastChapterRead = chapterNumber)
                                .toDbTrack()
                            // Trackers apply changes such as the status to this track; some return a search result
                            val _ = service.update(updatedTrack, true)
                            upsertTrack.await(updatedTrack.toDomainTrack(idRequired = true)!!)
                            delayedTrackingStore.remove(track.id)
                        } catch (e: Exception) {
                            delayedTrackingStore.add(track.id, chapterNumber)
                            if (setupJobOnFailure) {
                                DelayedTrackingUpdateWorker.setupTask(context)
                            }
                            throw e
                        }
                    }
                }
            }
                .awaitAll()
                .mapNotNull { it.exceptionOrNull() }
                .forEach { logcat(LogPriority.WARN, it) }
        }
    }

    /** Brings the trackers that count pages up to where the user is in the book, unless they are further already. */
    suspend fun awaitBookProgress(context: Context, mangaId: Long, setupJobOnFailure: Boolean = true) {
        val tracks = getTracks.await(mangaId).filter { trackerManager.get(it.trackerId)?.tracksPages == true }
        if (tracks.isEmpty()) return

        val progress = getChaptersByMangaId.await(mangaId).textProgress()
        tracks.forEach { track ->
            val service = trackerManager.get(track.trackerId)?.takeIf { it.isLoggedIn } ?: return@forEach
            if (pagesRead(progress, track.totalChapters) <= track.lastChapterRead) {
                delayedTrackingStore.remove(track.id)
                return@forEach
            }

            try {
                val remoteTrack = service.refresh(track.toDbTrack())
                val pages = pagesRead(progress, remoteTrack.total_chapters)
                if (pages > remoteTrack.last_chapter_read) {
                    remoteTrack.last_chapter_read = pages
                    val _ = service.update(remoteTrack, true)
                }
                upsertTrack.await(remoteTrack.toDomainTrack(idRequired = true)!!)
                delayedTrackingStore.remove(track.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.WARN, e)
                delayedTrackingStore.add(track.id, pagesRead(progress, track.totalChapters))
                if (setupJobOnFailure) DelayedTrackingUpdateWorker.setupTask(context)
            }
        }
    }
}
