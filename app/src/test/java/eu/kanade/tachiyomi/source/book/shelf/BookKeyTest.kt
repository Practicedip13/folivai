package eu.kanade.tachiyomi.source.book.shelf

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class BookKeyTest {

    private infix fun Pair<String, String?>.isSameAs(other: Pair<String, String?>) =
        BookKey(first, second).isSameBook(BookKey(other.first, other.second))

    @Test
    fun `subtitles, series, case and first names make no difference`() {
        ("Deep Work: Rules for Focused Success" to "Cal Newport") isSameAs ("deep work" to "C. Newport") shouldBe true
        ("Mort (Discworld, #4)" to "Terry Pratchett") isSameAs ("Mort" to null) shouldBe true
    }

    @Test
    fun `books of different authors or with a longer title are different`() {
        ("Selected Poems" to "W. H. Auden") isSameAs ("Selected Poems" to "Sylvia Plath") shouldBe false
        ("It" to "Stephen King") isSameAs ("It Ends with Us" to null) shouldBe false
        ("???" to null) isSameAs ("!!!" to null) shouldBe false
    }
}
