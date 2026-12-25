package eu.kanade.tachiyomi.source.book.paper

import eu.kanade.tachiyomi.source.book.paper.OpenLibrary.Companion.asQuery
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test

class OpenLibraryTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `a number from the back of a book is searched as one`() {
        "978-0-7352-1129-2".asQuery() shouldBe "isbn:9780735211292"
        "080442957x".asQuery() shouldBe "isbn:080442957X"
        "1984".asQuery() shouldBe "1984"
    }

    @Test
    fun `characters with a meaning in a search are left out`() {
        "Atomic Habits: (An Easy \"Way\")".asQuery() shouldBe "Atomic Habits An Easy Way"
        "  ".asQuery() shouldBe null
        "Don't".asQuery() shouldBe "Don't"
        "नई किताब".asQuery() shouldBe "नई किताब"
    }

    @Test
    fun `a book without most details can be read`() {
        val page = json.decodeFromString<OpenLibraryPage>(
            """{"numFound": 1, "start": 0, "docs": [{"key": "/works/OL1W", "title": "Bare"}]}""",
        )
        page.docs.single().run {
            coverUrl shouldBe null
            pages shouldBe null
            genres shouldBe emptyList()
        }
    }

    @Test
    fun `only subjects that read like a genre are kept`() {
        OpenLibraryBook(
            key = "/works/OL1W",
            title = "Habits",
            cover = 42,
            subjects = listOf(
                "habit",
                "Habit",
                "nyt:advice-how-to=2018-11-04",
                "Self-help",
                "BUSINESS & ECONOMICS / Personal Success",
            ),
        ).run {
            genres shouldBe listOf("Habit", "Self-help")
            coverUrl shouldBe "https://covers.openlibrary.org/b/id/42-L.jpg"
        }
    }
}
