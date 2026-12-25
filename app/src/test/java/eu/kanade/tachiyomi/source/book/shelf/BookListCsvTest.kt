package eu.kanade.tachiyomi.source.book.shelf

import io.kotest.matchers.shouldBe
import kotlinx.datetime.LocalDate
import org.junit.jupiter.api.Test

class BookListCsvTest {

    @Test
    fun `reads a list from Goodreads`() {
        // Each ' stands for a double quote
        val csv = "\uFEFF" + """
            Book Id,Title,Author,ISBN,ISBN13,My Rating,Number of Pages,Date Read,Exclusive Shelf,My Review
            1,'Mort (Discworld, #4)',Terry  Pratchett,'=''0061020680''','=''9780061020681''',5,243,2026/03/09,read,'Best ''Death'' book.<br/>Truly, <i>yes</i>'
            2,Untitled,Someone,'=''''','=''''',0,,,to-read,
            3,Now,Else,'=''080442957X''','=''''',0,12,,currently-reading,
        """.trimIndent().replace("'", "\"").replace("\n", "\r\n")
        BookListCsv.parse(csv) shouldBe listOf(
            ListedBook(
                title = "Mort (Discworld, #4)",
                author = "Terry Pratchett",
                isbn = "9780061020681",
                pages = 243,
                shelf = ListedBook.Shelf.Read,
                readOn = LocalDate(2026, 3, 9),
                stars = 5.0,
                review = "Best \"Death\" book.\nTruly, yes",
            ),
            ListedBook("Untitled", "Someone", null, null, ListedBook.Shelf.ToRead, null, null, null),
            ListedBook("Now", "Else", "080442957X", 12, ListedBook.Shelf.Reading, null, null, null),
        )
    }

    @Test
    fun `reads a list from StoryGraph`() {
        val csv = "Title,Authors,ISBN/UID,Read Status,Last Date Read,Star Rating,Review\n" +
            "\"Line\nbreak\",\"A, B\",9780061020681,read,2026-13-40,3.75,\n" +
            "Gone,C,B00ASIN,did-not-finish,,,\n"
        BookListCsv.parse(csv) shouldBe listOf(
            ListedBook("Line\nbreak", "A, B", "9780061020681", null, ListedBook.Shelf.Read, null, 3.75, null),
            ListedBook("Gone", "C", null, null, ListedBook.Shelf.ToRead, null, null, null),
        )
    }

    @Test
    fun `anything else is refused`() {
        BookListCsv.parse("") shouldBe null
        BookListCsv.parse("Title,Author\nA,B") shouldBe null
        BookListCsv.parse("%PDF-1.7") shouldBe null
    }
}
