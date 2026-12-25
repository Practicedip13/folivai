package eu.kanade.tachiyomi.source.book.paper

import android.content.Context
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.UnmeteredSource
import eu.kanade.tachiyomi.source.book.shelf.ListedBook
import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import eu.kanade.tachiyomi.source.model.UpdateStrategy
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.domain.source.model.BookSourceIds
import tachiyomi.i18n.MR
import kotlin.math.roundToInt

/** Published books that are read on paper. An entry has one chapter, the copy the reader holds. */
class PaperBookSource(
    private val context: Context,
    private val openLibrary: OpenLibrary,
) : Source, UnmeteredSource {

    override val id: Long = BookSourceIds.PAPER

    override val name: String = context.stringResource(MR.strings.book_source_paper)

    override val language: String = "und"

    override val supportsLatest: Boolean = false

    override fun toString() = name

    override fun getFilterList() = FilterList(SubjectFilter(context))

    override suspend fun getPopularManga(page: Int): MangasPage = search(page, "", DEFAULT_SUBJECT)

    override suspend fun getLatestUpdates(page: Int): MangasPage = throw UnsupportedOperationException("Unused")

    override suspend fun getSearchManga(page: Int, query: String, filters: FilterList): MangasPage {
        val subject = filters.filterIsInstance<SubjectFilter>().firstOrNull()?.subject
        return search(page, query, subject ?: DEFAULT_SUBJECT.takeIf { query.isBlank() })
    }

    private suspend fun search(page: Int, query: String, subject: String?): MangasPage {
        val result = openLibrary.search(query, subject, page)
        val hasNextPage = result.numFound > page * OpenLibrary.PAGE_SIZE
        val books = result.docs.map { SManga.create().apply { fillFrom(it) } }
        val byHand = query.trim().takeIf { it.isNotEmpty() && !hasNextPage }?.let(::createByHand)
        return MangasPage(books + listOfNotNull(byHand), hasNextPage)
    }

    /** @param found the book in the catalogue, if it is there. */
    fun createFrom(book: ListedBook, found: OpenLibraryBook?): SManga =
        if (found != null) {
            SManga.create().apply { fillFrom(found) }
        } else {
            createByHand(book.title).apply {
                url = BY_HAND_PREFIX + listOfNotNull(book.title, book.author).joinToString(" ").lowercase()
                author = book.author
                description = null
            }
        }

    /** For a book the catalogue doesn't have, the last result is the book as it was searched for. */
    private fun createByHand(title: String): SManga = SManga.create().apply {
        url = BY_HAND_PREFIX + title.lowercase()
        this.title = title
        description = context.stringResource(MR.strings.paper_book_by_hand)
        status = SManga.COMPLETED
        update_strategy = UpdateStrategy.ONLY_FETCH_ONCE
        initialized = true
    }

    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate = SMangaUpdate(
        manga = { if (fetchDetails) getDetails(manga) else manga },
        chapters = { if (fetchChapters) listOf(createCopy(manga)) else chapters },
    )

    private suspend fun getDetails(manga: SManga): SManga = coroutineScope {
        if (manga.url.startsWith(BY_HAND_PREFIX)) return@coroutineScope manga
        val book = async { openLibrary.find(manga.url) }
        val description = async { openLibrary.getDescription(manga.url) }
        manga.apply {
            book.await()?.let { fillFrom(it) }
            this.description = description.await()
        }
    }

    private fun SManga.fillFrom(book: OpenLibraryBook) {
        url = book.key
        title = book.title
        author = book.authors.take(MAX_AUTHORS).joinToString()
        thumbnail_url = book.coverUrl
        genres = book.genres
        status = SManga.COMPLETED
        // A published book has no new chapters to look for
        update_strategy = UpdateStrategy.ONLY_FETCH_ONCE
        rating = book.rating?.let { SManga.Rating((it * 20).roundToInt().coerceIn(0, 100), book.ratings) }
        externalLinks = listOf(SManga.ExternalLink("Open Library", OpenLibrary.URL + book.key, null))
        extraInfo = listOfNotNull(
            book.pages?.let { SManga.ExtraInfo(context.stringResource(MR.strings.paper_book_pages), "$it") },
            book.year?.let { SManga.ExtraInfo(context.stringResource(MR.strings.paper_book_year), "$it") },
        )
        memo = buildJsonObject { book.pages?.let { put(PAGES_KEY, it) } }
    }

    fun createCopy(manga: SManga) = SChapter.create().apply {
        url = manga.url
        name = context.stringResource(MR.strings.paper_book_copy)
        number = "1"
    }

    override suspend fun getPageList(chapter: SChapter): List<Page> = throw UnsupportedOperationException("Unused")

    companion object {
        private const val BY_HAND_PREFIX = "by-hand/"
        private const val DEFAULT_SUBJECT = "self-help"
        private const val MAX_AUTHORS = 3
        private const val PAGES_KEY = "pages"

        /** How many pages the catalogue says the book has, from the memo of its entry. */
        fun pagesOf(memo: JsonObject): Int? = (memo[PAGES_KEY] as? JsonPrimitive)?.intOrNull?.takeIf { it > 0 }
    }
}

private class SubjectFilter(context: Context) : Filter.Select<String>(
    context.stringResource(MR.strings.paper_book_subject),
    arrayOf(context.stringResource(MR.strings.all), *SUBJECTS.map { it.first }.toTypedArray()),
) {
    val subject: String? get() = SUBJECTS.getOrNull(state - 1)?.second

    private companion object {
        val SUBJECTS = listOf(
            "Self-help" to "self-help",
            "Habits" to "habit",
            "Psychology" to "psychology",
            "Business" to "business",
            "Money" to "personal finance",
            "Philosophy" to "philosophy",
            "Biography" to "biography",
            "History" to "history",
            "Science" to "science",
            "Health" to "health",
            "Fiction" to "fiction",
            "Fantasy" to "fantasy",
            "Science fiction" to "science fiction",
            "Mystery" to "mystery",
            "Romance" to "romance",
        )
    }
}
