package tachiyomi.domain.highlight.service

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.domain.highlight.model.Highlight
import tachiyomi.domain.highlight.model.HighlightColor
import tachiyomi.domain.highlight.model.HighlightWithBook
import tachiyomi.domain.manga.model.MangaCover
import kotlin.time.Instant

class HighlightExportTest {

    private fun highlight(book: Long, title: String, progress: Int, quote: String, note: String = "") =
        HighlightWithBook(
            highlight = Highlight(
                id = progress.toLong(),
                mangaId = book,
                chapterId = book,
                range = null,
                progress = progress,
                quote = quote,
                note = note,
                color = HighlightColor.Amber,
                createdAt = Instant.fromEpochSeconds(progress.toLong()),
            ),
            title = title,
            author = "An Author".takeIf { book == 1L },
            cover = MangaCover(book, 1L, true, null, null),
        )

    @Test
    fun `quotes are in reading order under their book`() {
        listOf(
            highlight(2, "Zen", 10, "Only"),
            highlight(1, "Habits", 500, "Second\n\nparagraph", note = "Try this"),
            highlight(1, "Habits", 100, "First"),
        ).toMarkdown() shouldBe """
            # Habits
            *An Author*

            > First

            > Second
            >
            > paragraph

            Try this

            # Zen

            > Only

        """.trimIndent()
    }
}
