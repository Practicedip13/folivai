package eu.kanade.tachiyomi.ui.reader

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class PageProgressTest {

    @Test
    fun `every page comes back as itself`() {
        for (count in listOf(1, 2, 3, 7, 320, 999, 5000, 10_001)) {
            for (page in 0 until count) {
                PageProgress.pageOf(PageProgress.progressOf(page, count), count) shouldBe page
            }
        }
    }

    @Test
    fun `only the last page finishes the book`() {
        PageProgress.progressOf(299, 300) shouldBe 10_000
        PageProgress.progressOf(298, 300) shouldBe 9966
        PageProgress.progressOf(0, 300) shouldBe 0
    }

    @Test
    fun `progress from text lands on a page`() {
        PageProgress.pageOf(5000, 101) shouldBe 50
        PageProgress.pageOf(10_000, 101) shouldBe 100
    }
}
