package tachiyomi.domain.chapter.service

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter

class TextProgressTest {

    private fun chapter(progress: Int, read: Boolean = false) =
        Chapter.create().copy(lastPageRead = progress, read = read)

    @Test
    fun `counts how far the book is read`() {
        listOf(chapter(4200)).textProgress() shouldBe 0.42
        listOf(chapter(0, read = true)).textProgress() shouldBe 1.0
        listOf(chapter(0, read = true), chapter(5000)).textProgress() shouldBe 0.75
        emptyList<Chapter>().textProgress() shouldBe 0.0
    }

    @Test
    fun `turns progress into pages`() {
        pagesRead(0.42, 300) shouldBe 126.0
        pagesRead(0.9999, 300) shouldBe 299.0
        pagesRead(1.0, 300) shouldBe 300.0
        pagesRead(0.5, 0) shouldBe 0.0
    }
}
