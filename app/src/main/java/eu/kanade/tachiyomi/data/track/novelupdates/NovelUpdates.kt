// Adapted from https://github.com/tsundoku-otaku/tsundoku
// Copyright Tsundoku contributors, Apache-2.0
package eu.kanade.tachiyomi.data.track.novelupdates

import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.database.models.Track
import eu.kanade.tachiyomi.data.track.BaseTracker
import eu.kanade.tachiyomi.data.track.TrackerDependencies
import eu.kanade.tachiyomi.data.track.model.TrackSearch
import kotlinx.serialization.json.Json
import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.domain.manga.model.ContentType
import tachiyomi.i18n.MR
import java.net.URLDecoder
import kotlin.math.absoluteValue
import tachiyomi.domain.track.model.Track as DomainTrack

@Inject
@SingleIn(AppScope::class)
class NovelUpdates(
    private val dependencies: TrackerDependencies,
    json: Json,
) : BaseTracker(100L, "NovelUpdates", dependencies) {

    private val api by lazy { NovelUpdatesApi(client, json) }

    override val supportedContentTypes: Set<ContentType> = setOf(ContentType.Novel)

    override fun getLogo() = R.drawable.brand_novelupdates

    override fun getStatusList(): List<Long> = listOf(READING, COMPLETED, ON_HOLD, DROPPED, PLAN_TO_READ)

    override fun getStatus(status: Long): StringResource? = when (status) {
        READING -> MR.strings.reading
        COMPLETED -> MR.strings.completed
        ON_HOLD -> MR.strings.on_hold
        DROPPED -> MR.strings.dropped
        PLAN_TO_READ -> MR.strings.plan_to_read
        else -> null
    }

    override fun getReadingStatus(): Long = READING

    override fun getRereadingStatus(): Long = READING

    override fun getCompletionStatus(): Long = COMPLETED

    // Ratings on the site are public reviews, not a private score
    override fun getScoreList(): List<String> = emptyList()

    override fun displayScore(track: DomainTrack): String = ""

    override suspend fun update(track: Track, didReadChapter: Boolean): Track {
        requireLogin()
        if (didReadChapter && track.status != COMPLETED) track.status = READING

        val series = api.getSeries(track.remote_id)
        // A list of the user's own counts as reading, so progress alone never moves a series off it
        val currentStatus = series.listId?.let { NovelUpdatesParser.statusOf(it, series.listName) }
        if (currentStatus != track.status) {
            val listId = NovelUpdatesParser.listFor(track.status, api.getLists())
                ?: error("NovelUpdates: you have no reading list for this status")
            api.moveToList(series.id, listId)
        }
        api.setProgress(series.id, track.last_chapter_read.toInt())
        return track
    }

    override suspend fun bind(track: Track, hasReadChapters: Boolean): Track {
        requireLogin()
        val series = api.getSeries(track.tracking_url)
        track.remote_id = series.id
        track.score = 0.0

        val listId = series.listId
        track.last_chapter_read = if (listId != null) api.getProgress(series.id)?.toDouble() ?: 0.0 else 0.0
        val remoteStatus = listId?.let { NovelUpdatesParser.statusOf(it, series.listName) }
        track.status = when {
            remoteStatus == null || remoteStatus == PLAN_TO_READ -> if (hasReadChapters) READING else PLAN_TO_READ
            else -> remoteStatus
        }
        return if (track.status == remoteStatus) track else update(track)
    }

    override suspend fun search(query: String, contentType: ContentType): List<TrackSearch> {
        return api.search(query).map { result ->
            TrackSearch.create(id).apply {
                // [bind] reads the real id from the series page, this only has to tell results apart until then
                remote_id = result.id ?: result.url.hashCode().toLong().absoluteValue
                title = result.title
                tracking_url = result.url
                cover_url = result.coverUrl
                summary = result.summary
            }
        }
    }

    override suspend fun refresh(track: Track): Track {
        requireLogin()
        val series = api.getSeries(track.remote_id)
        series.listId?.let { track.status = NovelUpdatesParser.statusOf(it, series.listName) }
        api.getProgress(series.id)?.let { track.last_chapter_read = it.toDouble() }
        return track
    }

    /** The site has no login for apps. The user logs in on its own page, and [completeLogin] takes it from there. */
    override suspend fun login(username: String, password: String) {
        val _ = completeLogin()
    }

    /** @return whether the user is logged in on the site. */
    fun completeLogin(): Boolean {
        val username = loginCookie()?.username() ?: return false
        // The session stays in the cookie store, the password only marks the tracker as logged in
        saveCredentials(username, "cookie")
        saveDisplayUsername(username)
        return true
    }

    override fun logout() {
        super.logout()
        val names = networkService.cookieJar.get(siteUrl).map { it.name }.filter { it.startsWith("wordpress_") }
        networkService.cookieJar.remove(siteUrl, names)
    }

    override suspend fun updateUserConfig() {
        requireLogin()
        val _ = completeLogin()
    }

    private fun requireLogin() {
        check(loginCookie() != null) { dependencies.context.stringResource(MR.strings.novelupdates_login_expired) }
    }

    private fun loginCookie(): Cookie? =
        networkService.cookieJar.get(siteUrl).find { it.name.startsWith("wordpress_logged_in") }

    /** WordPress keeps the name of the user first in the cookie. */
    private fun Cookie.username(): String =
        URLDecoder.decode(value, "UTF-8").substringBefore('|').ifEmpty { name }

    companion object {
        const val READING = 1L
        const val COMPLETED = 2L
        const val ON_HOLD = 3L
        const val DROPPED = 4L
        const val PLAN_TO_READ = 5L

        private val siteUrl = NovelUpdatesApi.BASE_URL.toHttpUrl()
    }
}
