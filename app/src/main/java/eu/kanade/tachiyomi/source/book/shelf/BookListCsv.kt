package eu.kanade.tachiyomi.source.book.shelf

import kotlinx.datetime.LocalDate

/** A book from the list that Goodreads or StoryGraph exports. */
data class ListedBook(
    val title: String,
    val author: String?,
    val isbn: String?,
    val pages: Int?,
    val shelf: Shelf,
    val readOn: LocalDate?,
    /** Out of 5, with the quarters that StoryGraph has. */
    val stars: Double?,
    val review: String?,
) {
    enum class Shelf { ToRead, Reading, Read }
}

object BookListCsv {

    /** @return the books in [text], or null if it isn't a list from either of them. */
    fun parse(text: String): List<ListedBook>? {
        val rows = parseRows(text.removePrefix("\uFEFF"))
        val columns =
            rows.firstOrNull()?.withIndex()?.associate { (index, name) -> name.trim() to index } ?: return null
        val readers = listOf(::readGoodreads to "Exclusive Shelf", ::readStoryGraph to "Read Status")
        val read = readers.firstOrNull { (_, column) -> column in columns }?.first ?: return null
        return rows.drop(1).mapNotNull { row ->
            read { column -> columns[column]?.let(row::getOrNull)?.trim()?.ifEmpty { null } }
        }
    }

    private fun readGoodreads(cell: (String) -> String?): ListedBook? = ListedBook(
        title = cell("Title") ?: return null,
        author = cell("Author")?.replace(SPACES, " "),
        isbn = cell("ISBN13")?.asIsbn() ?: cell("ISBN")?.asIsbn(),
        pages = cell("Number of Pages")?.toIntOrNull()?.takeIf { it > 0 },
        shelf = shelfOf(cell("Exclusive Shelf")),
        readOn = cell("Date Read")?.asDate(),
        // No stars means that there is no rating
        stars = cell("My Rating")?.toDoubleOrNull()?.takeIf { it > 0 },
        review = cell("My Review")?.withoutHtml(),
    )

    private fun readStoryGraph(cell: (String) -> String?): ListedBook? = ListedBook(
        title = cell("Title") ?: return null,
        author = cell("Authors"),
        isbn = cell("ISBN/UID")?.asIsbn(),
        pages = null,
        shelf = shelfOf(cell("Read Status")),
        readOn = cell("Last Date Read")?.asDate(),
        stars = cell("Star Rating")?.toDoubleOrNull()?.takeIf { it > 0 },
        review = cell("Review")?.withoutHtml(),
    )

    private fun shelfOf(name: String?) = when (name) {
        "read" -> ListedBook.Shelf.Read
        "currently-reading" -> ListedBook.Shelf.Reading
        else -> ListedBook.Shelf.ToRead
    }

    /** Goodreads writes it as a formula, ="0735211299", to keep the zeros at its start in a spreadsheet. */
    private fun String.asIsbn(): String? =
        filter { it.isDigit() || it == 'X' || it == 'x' }.uppercase().takeIf { it.length == 10 || it.length == 13 }

    private fun String.asDate(): LocalDate? {
        val (year, month, day) = DATE.matchEntire(this)?.destructured ?: return null
        return LocalDate.parseOrNull("$year-${month.padStart(2, '0')}-${day.padStart(2, '0')}")
    }

    private fun LocalDate.Companion.parseOrNull(text: String): LocalDate? = try {
        parse(text)
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun String.withoutHtml(): String? =
        replace(LINE_BREAK, "\n").replace(TAG, "").trim().ifEmpty { null }

    /** Cells can hold commas, line breaks and doubled quotes between quotes. */
    private fun parseRows(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var isQuoted = false
        fun endCell() {
            row.add(cell.toString())
            cell.clear()
        }
        fun endRow() {
            endCell()
            if (row.any { it.isNotBlank() }) rows.add(row)
            row = mutableListOf()
        }
        var index = 0
        while (index < text.length) {
            val char = text[index]
            when {
                isQuoted && char == '"' && text.getOrNull(index + 1) == '"' -> {
                    cell.append('"')
                    index++
                }
                char == '"' -> isQuoted = !isQuoted
                isQuoted -> cell.append(char)
                char == ',' -> endCell()
                char == '\n' -> endRow()
                char != '\r' -> cell.append(char)
            }
            index++
        }
        endRow()
        return rows
    }

    private val SPACES = Regex("\\s+")
    private val DATE = Regex("(\\d{4})[/-](\\d{1,2})[/-](\\d{1,2})")
    private val LINE_BREAK = Regex("<br\\s*/?>", RegexOption.IGNORE_CASE)
    private val TAG = Regex("</?[a-zA-Z][^>]*>")
}
