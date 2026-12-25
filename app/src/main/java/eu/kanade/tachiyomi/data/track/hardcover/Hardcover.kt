package eu.kanade.tachiyomi.data.track.hardcover

import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.BuildConfig
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.database.models.Track
import eu.kanade.tachiyomi.data.oauth.OAuthSession
import eu.kanade.tachiyomi.data.track.BaseTracker
import eu.kanade.tachiyomi.data.track.DeletableTracker
import eu.kanade.tachiyomi.data.track.TrackerDependencies
import eu.kanade.tachiyomi.data.track.model.TrackSearch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import tachiyomi.domain.manga.model.ContentType
import tachiyomi.i18n.MR
import java.io.IOException
import tachiyomi.domain.track.model.Track as DomainTrack

/** Tracks books by the page the user is on, which is kept where other trackers have the chapter. */
@Inject
@SingleIn(AppScope::class)
class Hardcover(
    dependencies: TrackerDependencies,
    json: Json,
) : BaseTracker(ID, "Hardcover", dependencies), DeletableTracker {

    override val supportsReadingDates: Boolean = true

    override val supportedContentTypes: Set<ContentType> = setOf(ContentType.Book)

    override val tracksPages: Boolean = true

    val session by lazy {
        OAuthSession(
            client = client,
            json = json,
            config = OAuthSession.Config(
                serviceName = name,
                clientId = BuildConfig.HARDCOVER_CLIENT_ID,
                redirectUri = "folivai://hardcover-auth",
                authorizeUrl = "https://hardcover.app/oauth2/authorize",
                tokenUrl = "https://api.hardcover.app/oauth2/token",
                scope = "read:me:content read:library write:library read:catalog",
                issuer = "https://api.hardcover.app",
            ),
            tokensPreference = trackPreferences.trackToken(this),
            pendingPreference = trackPreferences.trackPendingLogin(this),
            onExpired = { super.logout() },
        )
    }

    private val api by lazy { HardcoverApi(id, client, session.interceptor) }

    // An update takes several requests, and two at once could each start a read
    private val updateLock = Mutex()

    override fun getLogo() = R.drawable.brand_hardcover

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

    // Reading a finished book again is reading it, with dates of its own
    override fun getRereadingStatus(): Long = -1

    override fun getCompletionStatus(): Long = COMPLETED

    override fun getScoreList(): List<String> = SCORES.map { it.toString() }

    override fun indexToScore(index: Int): Double = SCORES[index]

    override fun get10PointScore(track: DomainTrack): Double = track.score * 2

    override fun displayScore(track: DomainTrack): String = track.score.toString()

    override suspend fun update(track: Track, didReadChapter: Boolean): Track = updateLock.withLock {
        if (didReadChapter && track.status != COMPLETED) {
            if (track.total_chapters > 0 && track.last_chapter_read.toLong() >= track.total_chapters) {
                track.status = COMPLETED
                track.finished_reading_date = System.currentTimeMillis()
            } else {
                track.status = READING
            }
        }

        var book = findBook(track)
        val rating = track.score.takeIf { it > 0 }
        val isStatusChanged = book.status != track.status
        if (isStatusChanged || book.rating != rating) api.updateBook(book.id, track.status, rating)
        if (isStatusChanged) {
            // Hardcover starts and ends reads along with the status, and dates them
            book = findBook(track)
            if (track.started_reading_date == 0L) track.started_reading_date = book.startedReading
            if (track.finished_reading_date == 0L) track.finished_reading_date = book.finishedReading
        }
        updateRead(track, book)

        track.library_id = book.id.toLong()
        track
    }

    private suspend fun updateRead(track: Track, book: HardcoverBook) {
        val pages = track.last_chapter_read.toInt()
        val startedAt = HardcoverBook.toDate(track.started_reading_date)
        // A read with an end is over, whatever the status is
        val finishedAt = HardcoverBook.toDate(track.finished_reading_date).takeIf { track.status == COMPLETED }

        val read = book.read?.takeIf { it.finishedAt == null || track.status == COMPLETED }
        if (read == null) {
            if (track.status != PLAN_TO_READ && (pages > 0 || startedAt != null)) {
                api.addRead(book.id, pages, startedAt, finishedAt)
            }
        } else if (read != HardcoverBook.Read(read.id, pages, startedAt, finishedAt)) {
            api.updateRead(read.id, pages, startedAt, finishedAt)
        }
    }

    private suspend fun findBook(track: Track): HardcoverBook = api.findLibraryBook(track.remote_id)
        ?: throw IOException("Hardcover: ${track.title} is not in your library")

    override suspend fun delete(track: DomainTrack) {
        val book = api.findLibraryBook(track.remoteId) ?: return
        api.deleteBook(book.id.toLong())
    }

    override suspend fun bind(track: Track, hasReadChapters: Boolean): Track {
        val book = api.findLibraryBook(track.remote_id)
        if (book == null) {
            api.addBook(track.remote_id, if (hasReadChapters) READING else PLAN_TO_READ)
            findBook(track).copyTo(track)
            return track
        }

        book.copyTo(track)
        if (!hasReadChapters || track.status == COMPLETED || track.status == READING) return track
        track.status = READING
        return update(track)
    }

    override suspend fun search(query: String, contentType: ContentType): List<TrackSearch> {
        if (query.startsWith(SEARCH_ID_PREFIX)) {
            query.substringAfter(SEARCH_ID_PREFIX).trim().toIntOrNull()?.let { return api.getBooks(listOf(it)) }
        }
        return api.search(query)
    }

    override suspend fun refresh(track: Track): Track {
        findBook(track).copyTo(track)
        return track
    }

    /** Logs in with what Hardcover sent the user back with. */
    suspend fun login(result: Map<String, String?>) {
        session.finish(result)
        try {
            val (userId, username) = api.getCurrentUser()
            saveDisplayUsername(username)
            // The tokens are kept by the session
            saveCredentials(userId.toString(), "oauth")
        } catch (e: Throwable) {
            logout()
            throw e
        }
    }

    override suspend fun login(username: String, password: String) = throw UnsupportedOperationException("Uses OAuth")

    override suspend fun updateUserConfig() {
        saveDisplayUsername(api.getCurrentUser().second)
    }

    override fun logout() {
        super.logout()
        session.clear()
    }

    companion object {
        const val ID = 101L

        const val PLAN_TO_READ = 1L
        const val READING = 2L
        const val COMPLETED = 3L
        const val ON_HOLD = 4L
        const val DROPPED = 5L

        private const val SEARCH_ID_PREFIX = "id:"

        private val SCORES = List(11) { it / 2.0 }
    }
}
