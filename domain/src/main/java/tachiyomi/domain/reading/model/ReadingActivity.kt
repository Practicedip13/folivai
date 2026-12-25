package tachiyomi.domain.reading.model

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import tachiyomi.domain.manga.model.ContentType
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/** How much was read on each day, up to [today]. */
data class ReadingActivity(
    val today: LocalDate,
    val goal: Duration,
    val timeByDay: Map<LocalDate, Duration>,
    val timeByType: Map<ContentType, Duration>,
) {
    val timeToday: Duration = timeOn(today)

    val goalProgress: Float =
        if (goal.isPositive()) (timeToday / goal).toFloat().coerceAtMost(1f) else 1f

    /** Days in a row with some reading. Today only counts once something was read, but doesn't break it before. */
    val currentStreak: Int = run {
        val last = if (isReadingDay(today)) today else today - ONE_DAY
        streakEndingOn(last)
    }

    val longestStreak: Int = timeByDay.keys
        .filter { isReadingDay(it) && !isReadingDay(it + ONE_DAY) }
        .maxOfOrNull(::streakEndingOn)
        ?: 0

    fun timeOn(day: LocalDate): Duration = timeByDay[day] ?: Duration.ZERO

    fun isReadingDay(day: LocalDate): Boolean = timeOn(day) >= MIN_TIME_FOR_A_DAY

    /** The seven days of the week that [today] is in. */
    fun currentWeek(firstDayOfWeek: DayOfWeek): List<LocalDate> {
        val daysIntoWeek = (today.dayOfWeek.isoDayNumber - firstDayOfWeek.isoDayNumber + 7) % 7
        val start = today - DatePeriod(days = daysIntoWeek)
        return List(7) { start + DatePeriod(days = it) }
    }

    private fun streakEndingOn(last: LocalDate): Int =
        generateSequence(last) { it - ONE_DAY }.takeWhile(::isReadingDay).count()

    companion object {
        /** Opening a chapter by mistake is not a day of reading. */
        val MIN_TIME_FOR_A_DAY = 1.minutes

        private val ONE_DAY = DatePeriod(days = 1)

        fun of(
            sessions: List<ReadingSession>,
            goal: Duration,
            today: LocalDate,
            timeZone: TimeZone,
        ): ReadingActivity = ReadingActivity(
            today = today,
            goal = goal,
            timeByDay = sessions
                .groupingBy { it.readAt.toLocalDateTime(timeZone).date }
                .fold(Duration.ZERO) { total, session -> total + session.duration },
            timeByType = sessions
                .groupingBy { it.contentType }
                .fold(Duration.ZERO) { total, session -> total + session.duration },
        )
    }
}
