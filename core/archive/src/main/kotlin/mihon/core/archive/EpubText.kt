package mihon.core.archive

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import java.net.URLDecoder

/**
 * Reads the text of an epub, one spine item at a time.
 *
 * @param open returns the contents of a file in the epub, or null if there is none at that path.
 */
class EpubText(private val files: EpubFiles) {

    data class Section(
        val path: String,
        /** Its name in the table of contents, if it has one. */
        val title: String?,
        /** Size of the file, to tell how much of the book it is. */
        val size: Int,
    )

    data class Metadata(val title: String?, val author: String?, val description: String?)

    private val packagePath: String by lazy {
        getXml("META-INF/container.xml")
            ?.selectFirst("rootfile[full-path]")
            ?.attr("full-path")
            ?: "OEBPS/content.opf"
    }

    private val packageDocument: Document? by lazy { getXml(packagePath) }

    private val items: Map<String, Element> by lazy {
        packageDocument?.select("manifest > item")?.associateBy { it.attr("id") }.orEmpty()
    }

    val sections: List<Section> by lazy(::readSections)

    val metadata: Metadata by lazy {
        Metadata(
            title = getMetadata("dc:title").firstOrNull(),
            author = getMetadata("dc:creator").joinToString().ifEmpty { null },
            // Often holds html, written as text
            description = getMetadata("dc:description").firstOrNull()?.let { Jsoup.parse(it).text() },
        )
    }

    /** The path of the image to show for the book, if it has any near its start. */
    val coverPath: String? by lazy {
        val coverId = packageDocument?.selectFirst("meta[name=cover]")?.attr("content")
        val item = items.values.find { "cover-image" in it.attr("properties").split(' ') }
            ?: items[coverId]?.takeIf { it.isImage }
            ?: items.values.find { it.isImage && it.attr("id").contains("cover", ignoreCase = true) }
        item?.let { resolve(packagePath, it.attr("href")) } ?: sections.take(COVER_SECTIONS).firstNotNullOfOrNull {
            val image = getDocument(it.path)?.selectFirst("img[src], image") ?: return@firstNotNullOfOrNull null
            val source = image.attr("src").ifEmpty { image.attr("xlink:href") }.ifEmpty { image.attr("href") }
            if (source.isEmpty() || source.startsWith("data:")) null else resolve(it.path, source)
        }
    }

    private val Element.isImage: Boolean get() = attr("media-type").startsWith("image/")

    private fun getMetadata(tag: String): List<String> =
        packageDocument?.getElementsByTag(tag)?.eachText().orEmpty().filter { it.isNotBlank() }

    fun getDocument(path: String): Document? = files.open(path)?.use { Jsoup.parse(it, null, "") }

    private fun readSections(): List<Section> {
        val packageDocument = packageDocument ?: return emptyList()
        val titles = getTitles(packageDocument)
        val paths = packageDocument.select("spine > itemref")
            .mapNotNull { items[it.attr("idref")] }
            .filter { it.attr("media-type") in TEXT_TYPES }
            .map { resolve(packagePath, it.attr("href")) }
        // A web novel can have thousands of them
        val sections = HashMap<String, Section>()
        files.readEach(paths.toSet()) { path, bytes ->
            sections[path] = Section(path, titles[path] ?: findHeading(bytes), bytes.size)
        }
        return paths.mapNotNull(sections::get)
    }

    /** Some books have no contents, or leave out parts of them. */
    private fun findHeading(bytes: ByteArray): String? =
        HEADING.find(bytes.decodeToString())
            ?.let { Jsoup.parseBodyFragment(it.groupValues[2]).text() }
            ?.takeIf { it.isNotBlank() && it.length <= MAX_HEADING_LENGTH }

    private fun getTitles(packageDocument: Document): Map<String, String> {
        val navPath = items.values.find { "nav" in it.attr("properties").split(' ') }
            ?.let { resolve(packagePath, it.attr("href")) }
        val fromNav = navPath?.let(::getDocument)
            ?.let { document -> document.selectFirst("nav[epub:type=toc]") ?: document.selectFirst("nav") }
            ?.select("a[href]")
            ?.map { resolve(navPath, it.attr("href")) to it.text() }
            .orEmpty()

        val entries = fromNav.ifEmpty {
            val ncxPath = items[packageDocument.selectFirst("spine")?.attr("toc")]
                ?.let { resolve(packagePath, it.attr("href")) }
            ncxPath?.let(::getXml)
                ?.select("navPoint")
                ?.mapNotNull { point ->
                    val source = point.selectFirst("content")?.attr("src") ?: return@mapNotNull null
                    resolve(ncxPath, source) to point.selectFirst("navLabel > text")?.text().orEmpty()
                }
                .orEmpty()
        }
        // The first entry of a file names it, later ones are headings inside it
        return entries.filter { it.second.isNotBlank() }.reversed().toMap()
    }

    private fun getXml(path: String): Document? =
        files.open(path)?.use { Jsoup.parse(it, null, "", Parser.xmlParser()) }?.also(::dropRootPrefix)

    /** Some books write every tag with the prefix of its namespace, such as opf:item for item. */
    private fun dropRootPrefix(document: Document) {
        val prefix = document.firstElementChild()?.tagName()?.substringBefore(':', "").orEmpty()
        if (prefix.isEmpty()) return
        document.allElements
            .filter { it.tagName().startsWith("$prefix:") }
            .forEach { val _ = it.tagName(it.tagName().substringAfter(':')) }
    }

    companion object {
        private const val COVER_SECTIONS = 3
        private const val MAX_HEADING_LENGTH = 80
        private val HEADING = Regex(
            "<h([1-3])\\b[^>]*>(.*?)</h\\1>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        private val TEXT_TYPES = setOf("application/xhtml+xml", "text/html")

        /** The path in the epub that [href] points to from the file at [from], without its fragment. */
        fun resolve(from: String, href: String): String {
            val target = decode(href.substringBefore('#'))
            if (target.isEmpty()) return from
            val parts = if (target.startsWith('/')) mutableListOf() else from.split('/').dropLast(1).toMutableList()
            target.split('/').forEach { part ->
                when (part) {
                    "", "." -> Unit
                    ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.lastIndex)
                    else -> parts.add(part)
                }
            }
            return parts.joinToString("/")
        }

        private fun decode(href: String): String = try {
            // Only a form turns a space into a plus, in a path it is just a plus
            URLDecoder.decode(href.replace("+", "%2B"), "UTF-8")
        } catch (_: IllegalArgumentException) {
            href
        }
    }
}
