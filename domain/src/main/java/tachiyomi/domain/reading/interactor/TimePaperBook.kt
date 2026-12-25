package tachiyomi.domain.reading.interactor

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import tachiyomi.domain.reading.model.PaperSession
import tachiyomi.domain.reading.service.ReadingPreferences
import kotlin.time.Instant

/** The timer for paper books. It is kept in the preferences, so it goes on when the app is closed. */
@Inject
class TimePaperBook(
    private val preferences: ReadingPreferences,
) {
    fun subscribe(): Flow<PaperSession?> = preferences.paperSession.changes().map(::decode)

    /** Starts or resumes the timer for [mangaId]. @return the session of another book that this ended. */
    fun start(mangaId: Long, now: Instant): PaperSession? {
        val current = decode(preferences.paperSession.get())
        val session = current?.takeIf { it.mangaId == mangaId } ?: PaperSession(mangaId, runningSince = null)
        save(session.resume(now))
        return current?.takeIf { it.mangaId != mangaId }
    }

    fun pause(now: Instant) {
        decode(preferences.paperSession.get())?.let { save(it.pause(now)) }
    }

    fun clear(mangaId: Long) {
        if (decode(preferences.paperSession.get())?.mangaId == mangaId) preferences.paperSession.delete()
    }

    private fun save(session: PaperSession) = preferences.paperSession.set(Json.encodeToString(session))

    private fun decode(value: String): PaperSession? = try {
        if (value.isEmpty()) null else Json.decodeFromString<PaperSession>(value)
    } catch (_: SerializationException) {
        null
    }
}
