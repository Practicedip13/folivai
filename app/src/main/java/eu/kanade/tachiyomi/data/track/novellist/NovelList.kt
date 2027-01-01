// Adapted from https://github.com/tsundoku-otaku/tsundoku
// Copyright Tsundoku contributors, Apache-2.0
package eu.kanade.tachiyomi.data.track.novellist

import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.database.models.Track
import eu.kanade.tachiyomi.data.track.BaseTracker
import eu.kanade.tachiyomi.data.track.DeletableTracker
import eu.kanade.tachiyomi.data.track.TrackerDependencies
import eu.kanade.tachiyomi.data.track.model.TrackSearch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import tachiyomi.domain.manga.model.ContentType
import tachiyomi.i18n.MR
import java.io.IOException
import java.util.UUID
import tachiyomi.domain.track.model.Track as DomainTrack

@Inject
@SingleIn(AppScope::class)
class NovelList(
    dependencies: TrackerDependencies,
    json: Json,
) : BaseTracker(ID, "NovelList", dependencies), DeletableTracker {

    override val supportedContentTypes: Set<ContentType> = setOf(ContentType.Novel)

    private val session by lazy {
        NovelListSession(
            client = client,
            json = json,
            tokensPreference = trackPreferences.trackToken(this),
            onExpired = { super.logout() },
        )
    }

    private val api by lazy { NovelListApi(client, session.interceptor, json) }

    override fun getLogo() = R.drawable.brand_novellist

    override fun getStatusList(): List<Long> = listOf(READING, COMPLETED, DROPPED, PLAN_TO_READ)

    override fun getStatus(status: Long): StringResource? = when (status) {
        READING -> MR.strings.reading
        COMPLETED -> MR.strings.completed
        DROPPED -> MR.strings.dropped
        PLAN_TO_READ -> MR.strings.plan_to_read
        else -> null
    }

    override fun getReadingStatus(): Long = READING

    override fun getRereadingStatus(): Long = -1

    override fun getCompletionStatus(): Long = COMPLETED

    override fun getScoreList(): List<String> = SCORES.map { it.toString() }

    override fun indexToScore(index: Int): Double = SCORES.elementAt(index).toDouble()

    override fun displayScore(track: DomainTrack): String = track.score.toString().removeSuffix(".0")

    override suspend fun update(track: Track, didReadChapter: Boolean): Track {
        if (didReadChapter && track.status != COMPLETED) {
            val isFinished = track.total_chapters > 0 && track.last_chapter_read.toLong() >= track.total_chapters
            track.status = if (isFinished) COMPLETED else READING
        }
        save(track, api.findEntry(track.novelId))
        return track
    }

    /** @param current what is on the site, as the parts of it that aren't tracked here have to be sent back. */
    private suspend fun save(track: Track, current: NovelListEntry?) {
        val entry = NovelListEntry(
            status = STATUSES.getValue(track.status),
            chaptersRead = track.last_chapter_read.toInt(),
            rating = track.score.takeIf { it >= 1 } ?: current?.rating,
            note = current?.note,
        )
        api.saveEntry(track.novelId, entry)
    }

    override suspend fun bind(track: Track, hasReadChapters: Boolean): Track {
        val entry = api.findEntry(track.novelId)
        if (entry == null) {
            track.status = if (hasReadChapters) READING else PLAN_TO_READ
            track.last_chapter_read = 0.0
            track.score = 0.0
            save(track, current = null)
            return track
        }

        entry.copyTo(track)
        if (hasReadChapters && track.status != COMPLETED && track.status != READING) {
            track.status = READING
            save(track, entry)
        }
        return track
    }

    override suspend fun search(query: String, contentType: ContentType): List<TrackSearch> =
        api.search(query).map { novel ->
            TrackSearch.create(id).apply {
                remote_id =
                    UUID.fromString(novel.id).let {
                        (it.mostSignificantBits xor it.leastSignificantBits) and
                            Long.MAX_VALUE
                    }
                title = novel.englishTitle.ifBlank { novel.rawTitle }
                // The site finds a novel by its name, and its API by the id after it
                tracking_url = "${NovelListApi.SITE_URL}/novels/${novel.slug}#${novel.id}"
                cover_url = novel.coverUrl
                summary = novel.description
                publishing_status = novel.status
                publishing_type = novel.language
                // Reaching the newest chapter of a novel that goes on doesn't finish it
                total_chapters = novel.chapterCount?.takeIf { novel.status == FINISHED_NOVEL } ?: 0
            }
        }

    override suspend fun refresh(track: Track): Track {
        val entry = api.findEntry(track.novelId)
            ?: throw IOException("NovelList: ${track.title} is not on your reading list")
        entry.copyTo(track)
        return track
    }

    override suspend fun delete(track: DomainTrack) = api.deleteEntry(track.remoteUrl.novelId())

    private fun NovelListEntry.copyTo(track: Track) {
        track.status = STATUSES.entries.find { it.value == status }?.key ?: READING
        track.last_chapter_read = chaptersRead.toDouble()
        track.score = rating ?: 0.0
    }

    private val Track.novelId: String get() = tracking_url.novelId()

    private fun String.novelId(): String = substringAfterLast('#')

    /** The user logs in on the site's own page, and [completeLogin] takes it from there. */
    override suspend fun login(username: String, password: String) {
        val _ = completeLogin()
    }

    /** @return whether the user is logged in on the site. */
    suspend fun completeLogin(): Boolean = withContext(Dispatchers.IO) {
        val cookies = networkService.cookieJar.get(siteUrl).filter(NovelListSession::isSessionCookie)
        if (!session.takeOver(cookies)) return@withContext false
        try {
            val user = api.getCurrentUser()
            saveDisplayUsername(user.username)
            // The tokens are kept by the session
            saveCredentials(user.id, "session")
        } catch (e: Throwable) {
            logout()
            throw e
        }
        // A login that both the site and the app renew ends for the one that is late
        networkService.cookieJar.remove(siteUrl, cookies.map { it.name })
        true
    }

    override suspend fun updateUserConfig() {
        saveDisplayUsername(api.getCurrentUser().username)
    }

    override fun logout() {
        super.logout()
        session.clear()
    }

    companion object {
        const val ID = 102L

        const val READING = 1L
        const val COMPLETED = 2L
        const val DROPPED = 3L
        const val PLAN_TO_READ = 4L

        private val STATUSES = mapOf(
            READING to "IN_PROGRESS",
            COMPLETED to "COMPLETED",
            DROPPED to "DROPPED",
            PLAN_TO_READ to "PLANNED",
        )

        private const val FINISHED_NOVEL = "COMPLETED"

        private val SCORES = 10 downTo 1

        private val siteUrl = NovelListApi.SITE_URL.toHttpUrl()
    }
}
