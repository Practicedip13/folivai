package tachiyomi.domain.reading.interactor

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import tachiyomi.domain.reading.model.ReadingActivity
import tachiyomi.domain.reading.repository.ReadingRepository
import tachiyomi.domain.reading.service.ReadingPreferences
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes

@Inject
class GetReadingActivity(
    private val repository: ReadingRepository,
    private val preferences: ReadingPreferences,
) {
    fun subscribe(): Flow<ReadingActivity> = combine(
        repository.getSessionsSince(Clock.System.now() - HISTORY_KEPT_IN_VIEW),
        preferences.dailyGoalMinutes.changes(),
    ) { sessions, goal ->
        val timeZone = TimeZone.currentSystemDefault()
        ReadingActivity.of(sessions, goal.minutes, Clock.System.todayIn(timeZone), timeZone)
    }

    private companion object {
        /** A year, and the days that complete its first week. */
        val HISTORY_KEPT_IN_VIEW = 372.days
    }
}
