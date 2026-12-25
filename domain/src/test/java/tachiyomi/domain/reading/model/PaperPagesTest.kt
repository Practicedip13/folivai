package tachiyomi.domain.reading.model

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.service.pagesRead
import tachiyomi.domain.manga.model.ContentType.Companion.TEXT_PROGRESS_MAX

class PaperPagesTest {

    @Test
    fun `every page survives being saved as progress`() {
        for (pageCount in listOf(1, 7, 320, 1225, 9999)) {
            for (page in 0..pageCount) PaperPages.at(PaperPages.progressOf(page, pageCount), pageCount) shouldBe page
        }
    }

    @Test
    fun `trackers get the page that was saved`() {
        for (pageCount in listOf(1, 7, 88, 100, 320, 1225, 9999)) {
            for (page in 0..pageCount) {
                val progress = PaperPages.progressOf(page, pageCount).toDouble() / TEXT_PROGRESS_MAX
                pagesRead(progress, pageCount.toLong()) shouldBe page.toDouble()
            }
        }
    }

    @Test
    fun `only the last page is the end`() {
        PaperPages.progressOf(319, 320) shouldBe 9969
        PaperPages.progressOf(320, 320) shouldBe 10_000
        PaperPages.progressOf(400, 320) shouldBe 10_000
    }
}
