package tachiyomi.domain.reading.model

import kotlinx.serialization.Serializable
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

/**
 * Time spent with a paper book. It goes by the clock and not by whether the app is open, since the phone is put away
 * for it.
 *
 * @param runningSince when the timer was last started, in milliseconds, or null while it is paused.
 */
@Serializable
data class PaperSession(
    val mangaId: Long,
    val runningSince: Long?,
    val timeBefore: Long = 0,
) {
    val isRunning: Boolean get() = runningSince != null

    fun elapsed(now: Instant): Duration {
        val current = runningSince?.let { now.toEpochMilliseconds() - it } ?: 0
        // The clock can be set back while it runs
        return (timeBefore + current.coerceAtLeast(0)).milliseconds
    }

    fun pause(now: Instant) = copy(runningSince = null, timeBefore = elapsed(now).inWholeMilliseconds)

    fun resume(now: Instant) = if (isRunning) this else copy(runningSince = now.toEpochMilliseconds())
}
