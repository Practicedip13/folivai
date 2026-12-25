package tachiyomi.domain.reading.model

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class PaperSessionTest {

    private val start = Instant.fromEpochSeconds(1_800_000_000)
    private val session = PaperSession(mangaId = 1, runningSince = null)

    @Test
    fun `only counts while it runs`() {
        val paused = session.resume(start).pause(start + 10.minutes)
        paused.elapsed(start + 60.minutes) shouldBe 10.minutes
        paused.resume(start + 60.minutes).elapsed(start + 65.minutes) shouldBe 15.minutes
    }

    @Test
    fun `resuming one that runs doesn't restart it`() {
        val running = session.resume(start)
        running.resume(start + 5.minutes).elapsed(start + 10.minutes) shouldBe 10.minutes
    }

    @Test
    fun `a clock that was set back doesn't take time away`() {
        session.resume(start).elapsed(start - 10.minutes) shouldBe Duration.ZERO
    }
}
