package eu.kanade.tachiyomi.ui.textreader

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class TextSearchTest {

    private fun find(query: String, text: String) =
        TextSearch.patternOf(query)?.let { TextSearch.find(0, text, it).toList() }

    @Test
    fun `text is counted like the page counts it`() {
        val text = TextSearch.textOf("<h1>One</h1>\n<p>Two <em>three</em><br>four &amp; five</p>")
        text shouldBe "One\nTwo threefour & five"
    }

    @Test
    fun `line breaks, case and the shape of quotes make no difference`() {
        find("DON'T break", "You don’t\n  break the chain")!!.single().run {
            start shouldBe 4
            end shouldBe 17
            snippet shouldBe "You don’t break the chain"
            snippet.substring(match) shouldBe "don’t break"
        }
    }

    @Test
    fun `what is typed is not a pattern`() {
        find("a.b", "acb a.b")!!.single().start shouldBe 4
        find("   ", "text") shouldBe null
        find("'", "it's")!!.single().start shouldBe 2
    }

    @Test
    fun `a snippet has whole words around the match`() {
        val text = "word ".repeat(50) + "needle " + "other ".repeat(50)
        find("needle", text)!!.single().run {
            snippet.substring(match) shouldBe "needle"
            snippet.split(' ').toSet() shouldBe setOf("word", "needle", "other")
        }
    }

    @Test
    fun `less time is left further down`() {
        TextSearch.minutesToRead("a".repeat(12_000)) shouldBe 10f
        TextSearch.minutesToRead("本".repeat(4_500)) shouldBe 10f
        TextSearch.minutesLeft(10f, 0.75f) shouldBe 3
        TextSearch.minutesLeft(10f, 1f) shouldBe 0
    }
}
