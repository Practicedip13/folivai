package eu.kanade.tachiyomi.ui.textreader

import eu.kanade.tachiyomi.source.novel.ChapterText
import mihon.core.archive.EpubFiles
import mihon.core.archive.EpubReader
import mihon.core.archive.EpubText
import org.jsoup.Jsoup
import java.io.ByteArrayInputStream
import java.io.Closeable
import java.util.concurrent.ConcurrentHashMap

/** What is open in the text reader, in one section or more. */
abstract class TextBook : Closeable {

    abstract val sections: List<EpubText.Section>

    val progress by lazy { TextProgress(sections.map { it.size }) }

    abstract fun sectionHtml(index: Int): String

    /** The image at [path], as the address of an image in [sectionHtml] names it. */
    abstract fun read(path: String): ByteArray?

    /** Searching goes through all of the book for each query. */
    private val texts = ConcurrentHashMap<Int, String>()

    fun sectionText(index: Int): String = texts.getOrPut(index) { TextSearch.textOf(sectionHtml(index)) }

    /** The texts of the sections at [indices], read together. */
    fun sectionTexts(indices: List<Int>): List<String> {
        val missing = indices.filterNot(texts::containsKey)
        if (missing.isNotEmpty()) forEachHtml(missing) { index, html -> texts[index] = TextSearch.textOf(html) }
        return indices.map(::sectionText)
    }

    protected open fun forEachHtml(indices: List<Int>, block: (index: Int, html: String) -> Unit) =
        indices.forEach { block(it, sectionHtml(it)) }
}

/**
 * An open epub. The page asks for images on threads of its own, and reading the file once it is closed would crash the
 * app, so every read is finished before another starts and none happens after [close].
 */
class EpubBook(private val epub: EpubReader) : TextBook() {

    private var isClosed = false

    private val text = EpubText(
        object : EpubFiles {
            override fun open(path: String) = read(path)?.let(::ByteArrayInputStream)

            override fun readEach(paths: Set<String>, block: (path: String, bytes: ByteArray) -> Unit) =
                this@EpubBook.readEach(paths, block)
        },
    )

    override val sections: List<EpubText.Section> get() = text.sections

    override fun sectionHtml(index: Int): String {
        val path = sections[index].path
        return text.getDocument(path)?.let { TextReaderHtml.sanitize(it, path) }.orEmpty()
    }

    override fun forEachHtml(indices: List<Int>, block: (index: Int, html: String) -> Unit) {
        val indicesByPath = indices.groupBy { sections[it].path }
        readEach(indicesByPath.keys) { path, bytes ->
            val html = TextReaderHtml.sanitize(Jsoup.parse(ByteArrayInputStream(bytes), null, ""), path)
            indicesByPath.getValue(path).forEach { block(it, html) }
        }
    }

    @Synchronized
    private fun readEach(paths: Set<String>, block: (path: String, bytes: ByteArray) -> Unit) {
        if (!isClosed) epub.readEach(paths, block)
    }

    @Synchronized
    override fun read(path: String): ByteArray? {
        if (isClosed) return null
        return epub.getInputStream(path)?.use { it.readBytes() }
    }

    @Synchronized
    override fun close() {
        if (isClosed) return
        isClosed = true
        epub.close()
    }
}

/** One chapter of a novel, with images that are loaded from the site as they are shown. */
class NovelChapter(private val chapter: ChapterText) : TextBook() {

    @Volatile
    private var isClosed = false

    override val sections = listOf(EpubText.Section(path = "", title = null, size = chapter.html.length))

    override fun sectionHtml(index: Int): String =
        TextReaderHtml.sanitizeOnline(Jsoup.parse(chapter.html, chapter.url))

    override fun read(path: String): ByteArray? {
        val url = TextReaderHtml.onlineImageOf(path)
        return if (isClosed || url == null) null else chapter.readImage(url)
    }

    override fun close() {
        isClosed = true
    }
}
