package tachiyomi.domain.reading.model

import io.kotest.matchers.shouldBe
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import org.junit.jupiter.api.Test
import tachiyomi.domain.manga.model.ContentType
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class ReadingActivityTest {

    private val today = LocalDate(2026, 12, 25)
    private val timeZone = TimeZone.of("Asia/Kolkata")

    private fun session(day: Int, duration: Duration, type: ContentType = ContentType.Book, hour: Int = 12) =
        ReadingSession(
            mangaId = 1,
            readAt = LocalDateTime(2026, 12, day, hour, 0).toInstant(timeZone),
            duration = duration,
            contentType = type,
        )

    private fun activity(vararg sessions: ReadingSession, goal: Duration = 20.minutes) =
        ReadingActivity.of(sessions.toList(), goal, today, timeZone)

    @Test
    fun `sessions of a day add up`() {
        val activity =
            activity(session(25, 5.minutes), session(25, 7.minutes, ContentType.Manga), session(24, 3.minutes))
        activity.timeToday shouldBe 12.minutes
        activity.goalProgress shouldBe 0.6f
        activity.timeByType shouldBe mapOf(ContentType.Book to 8.minutes, ContentType.Manga to 7.minutes)
    }

    @Test
    fun `a session counts on the local day it was read`() {
        // Still the 23rd in UTC
        val activity = activity(session(24, 5.minutes, hour = 2))
        activity.timeOn(LocalDate(2026, 12, 24)) shouldBe 5.minutes
    }

    @Test
    fun `a day without reading yet doesn't break the streak`() {
        activity(session(24, 5.minutes), session(23, 5.minutes)).currentStreak shouldBe 2
        activity(session(25, 5.minutes), session(24, 5.minutes), session(23, 5.minutes)).currentStreak shouldBe 3
    }

    @Test
    fun `a missed day ends the streak`() {
        val activity = activity(session(25, 5.minutes), session(23, 5.minutes), session(22, 5.minutes))
        activity.currentStreak shouldBe 1
        activity.longestStreak shouldBe 2
    }

    @Test
    fun `opening a chapter for a moment is not a day of reading`() {
        activity(session(25, 20.seconds)).currentStreak shouldBe 0
    }

    @Test
    fun `nothing read gives empty statistics`() {
        val activity = activity()
        activity.currentStreak shouldBe 0
        activity.longestStreak shouldBe 0
        activity.goalProgress shouldBe 0f
    }

    @Test
    fun `the week starts on the day it does for the reader`() {
        activity().currentWeek(DayOfWeek.MONDAY).first() shouldBe LocalDate(2026, 12, 21)
        activity().currentWeek(DayOfWeek.SUNDAY).first() shouldBe LocalDate(2026, 12, 20)
        activity().currentWeek(DayOfWeek.FRIDAY).first() shouldBe today
        activity().currentWeek(DayOfWeek.SATURDAY).last() shouldBe today
    }
}
