package eu.kanade.tachiyomi.ui.textreader

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class TextContentsTest {

    private fun namesOf(vararg titles: String?) =
        TextContents.namesOf(titles.toList(), start = "Start", untitled = { "Section $it" })

    @Test
    fun `parts without a title belong to the chapter before them`() {
        namesOf(null, "One", null, null, "Two") shouldBe listOf("Start", "One", "One", "One", "Two")
    }

    @Test
    fun `a book without titles has its parts numbered`() {
        namesOf(null, null) shouldBe listOf("Section 1", "Section 2")
    }

    @Test
    fun `each chapter is listed once, at its first part`() {
        TextContents.entriesOf(namesOf(null, null, "One", null, "Two")) shouldBe listOf(
            IndexedValue(0, "Start"),
            IndexedValue(2, "One"),
            IndexedValue(4, "Two"),
        )
    }

    @Test
    fun `a book without parts has no contents`() {
        TextContents.entriesOf(namesOf()) shouldBe emptyList()
    }
}
