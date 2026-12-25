package eu.kanade.tachiyomi.source.book

import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.UnmeteredSource
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import eu.kanade.tachiyomi.source.model.UpdateStrategy
import eu.kanade.tachiyomi.util.lang.compareToCaseInsensitiveNaturalOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga
import tachiyomi.source.local.LocalSource
import tachiyomi.source.local.io.Format
import tachiyomi.source.local.isFileBased

/** Lists the books of a [shelf]. Every file is an entry with one chapter, the file itself. */
class BookSource(
    override val id: Long,
    override val name: String,
    private val shelf: BookShelf,
    private val infoStore: BookInfoStore,
) : Source, UnmeteredSource {

    override val language: String = "und"

    override val supportsLatest: Boolean = true

    override fun toString() = name

    /** The books as they were when the first page was asked for, which the next pages go on from. */
    @Volatile
    private var listing: List<BookFile>? = null

    override suspend fun getPopularManga(page: Int) = getSearchManga(page, "", FilterList())

    override suspend fun getLatestUpdates(page: Int): MangasPage =
        getPage(page) { books -> books.sortedByDescending { it.modified } }

    override suspend fun getSearchManga(page: Int, query: String, filters: FilterList): MangasPage =
        getPage(page) { books ->
            books.filter { isMatch(it, query.trim()) }
                .sortedWith { a, b -> a.name.compareToCaseInsensitiveNaturalOrder(b.name) }
        }

    /** Whether the file is named so, or the book inside is, which is the name that is shown. */
    private fun isMatch(book: BookFile, query: String): Boolean {
        if (book.name.contains(query, ignoreCase = true)) return true
        val info = infoStore.get(id, book)
        return listOfNotNull(info?.title, info?.author).any { it.contains(query, ignoreCase = true) }
    }

    private suspend fun getPage(page: Int, arrange: (List<BookFile>) -> List<BookFile>): MangasPage =
        withContext(Dispatchers.IO) {
            val books = listing.takeIf { page > 1 } ?: shelf.list().also { listing = it }
            val arranged = arrange(books)
            val shown = arranged.drop((page - 1) * PAGE_SIZE).take(PAGE_SIZE)
            val entries = shown.map { book -> async { SManga.create().fillFrom(book, getInfo(book)) } }.awaitAll()
            MangasPage(entries, hasNextPage = arranged.size > page * PAGE_SIZE)
        }

    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate = SMangaUpdate(
        manga = { if (fetchDetails) getDetails(manga) else manga },
        chapters = { if (fetchChapters) listOf(getChapter(manga)) else chapters },
    )

    private suspend fun getDetails(manga: SManga): SManga = withContext(Dispatchers.IO) {
        val book = shelf.find(manga.url)
        // Someone who opens a book is about to read it, so fetching it now is no waste unless it's huge
        val info = getInfo(book)
            ?: if (book.size <= MAX_SIZE_FOR_DETAILS) infoStore.read(id, book, shelf.open(book.id)) else null
        manga.fillFrom(book, info)
    }

    fun hasInfo(book: BookFile): Boolean = infoStore.get(id, book) != null

    /** The entry of [book] with what the file says about itself. */
    suspend fun fetch(book: BookFile): SManga = withContext(Dispatchers.IO) {
        val info = shelf.inspect(book.id) { file -> infoStore.get(id, book) ?: infoStore.read(id, book, file) }
        SManga.create().fillFrom(book, info)
    }

    private suspend fun getInfo(book: BookFile): BookInfo? = infoStore.get(id, book)
        ?: shelf.getAvailableFile(book)?.let { infoStore.read(id, book, it) }

    private fun SManga.fillFrom(book: BookFile, info: BookInfo?): SManga = apply {
        url = book.id
        title = info?.title ?: book.name.substringBeforeLast('.')
        author = info?.author
        description = info?.description
        thumbnail_url = info?.cover?.let { "file://$it" }
        status = SManga.COMPLETED
        // A file has no new chapters to look for
        update_strategy = UpdateStrategy.ONLY_FETCH_ONCE
    }

    private suspend fun getChapter(manga: SManga): SChapter {
        val book = shelf.find(manga.url)
        return SChapter.create().apply {
            url = book.id
            name = book.name.substringAfterLast('.').uppercase()
            number = "1"
            date_upload = book.modified
        }
    }

    suspend fun getFormat(chapter: SChapter): Format = Format.valueOf(shelf.open(chapter.url))

    override suspend fun getPageList(chapter: SChapter): List<Page> = throw UnsupportedOperationException("Unused")

    private companion object {
        const val PAGE_SIZE = 20
        const val MAX_SIZE_FOR_DETAILS = 50L * 1024 * 1024
    }
}

/** The file [chapter] is read from, or null if this source has none. */
suspend fun Source.openFile(chapter: SChapter): Format? = when (this) {
    is LocalSource -> getFormat(chapter)
    is BookSource -> getFormat(chapter)
    else -> null
}

/** Whether [chapter] is a PDF, which has pages to look at rather than text to lay out, whatever the entry is. */
fun Manga.isPdf(chapter: Chapter?): Boolean = isFileBased() && chapter?.url?.endsWith(".pdf", ignoreCase = true) == true
