package eu.kanade.tachiyomi.data.track

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.data.track.anilist.Anilist
import eu.kanade.tachiyomi.data.track.hardcover.Hardcover
import eu.kanade.tachiyomi.data.track.myanimelist.MyAnimeList
import eu.kanade.tachiyomi.data.track.novelupdates.NovelUpdates
import kotlinx.coroutines.flow.combine
import tachiyomi.domain.manga.model.ContentType

@Inject
@SingleIn(AppScope::class)
class TrackerManager(
    val myAnimeList: MyAnimeList,
    val aniList: Anilist,
    val novelUpdates: NovelUpdates,
    val hardcover: Hardcover,
) {

    val trackers = listOf<Tracker>(
        myAnimeList,
        aniList,
        novelUpdates,
        hardcover,
    )

    fun supports(contentType: ContentType) = trackers.any { contentType in it.supportedContentTypes }

    fun loggedInTrackers() = trackers.filter { it.isLoggedIn }

    fun loggedInTrackersFlow() = combine(trackers.map { it.isLoggedInFlow }) {
        it.mapIndexedNotNull { index, isLoggedIn ->
            if (isLoggedIn) trackers[index] else null
        }
    }

    fun get(id: Long) = trackers.find { it.id == id }

    fun getAll(ids: Set<Long>) = trackers.filter { it.id in ids }
}
