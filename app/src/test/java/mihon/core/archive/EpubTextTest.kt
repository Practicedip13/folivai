package mihon.core.archive

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class EpubTextTest {

    private fun epub(vararg files: Pair<String, String>): EpubText {
        val contents = files.toMap()
        return EpubText(
            object : EpubFiles {
                override fun open(path: String) = contents[path]?.byteInputStream()

                override fun readEach(paths: Set<String>, block: (path: String, bytes: ByteArray) -> Unit) =
                    contents.filterKeys {
                        it in paths
                    }.forEach { (path, text) -> block(path, text.encodeToByteArray()) }
            },
        )
    }

    private val container = "META-INF/container.xml" to
        """<container><rootfiles><rootfile full-path="OEBPS/book.opf"/></rootfiles></container>"""

    private fun opf(extraItem: String, spine: String = "<spine>") = "OEBPS/book.opf" to """
        <package><manifest>
          <item id="b" href="text/two%20b.xhtml" media-type="application/xhtml+xml"/>
          <item id="a" href="text/one.xhtml" media-type="application/xhtml+xml"/>
          <item id="gone" href="text/gone.xhtml" media-type="application/xhtml+xml"/>
          <item id="css" href="style.css" media-type="text/css"/>
          $extraItem
        </manifest>$spine<itemref idref="a"/><itemref idref="gone"/><itemref idref="b"/></spine></package>
    """

    private val one = "OEBPS/text/one.xhtml" to "<p>1</p>"
    private val two = "OEBPS/text/two b.xhtml" to "<p>two</p>"

    @Test
    fun `reads sections in order with titles from an epub 3 nav`() {
        val sections = epub(
            container,
            opf("""<item id="n" href="nav.xhtml" properties="scripted nav" media-type="application/xhtml+xml"/>"""),
            "OEBPS/nav.xhtml" to """
                <nav epub:type="landmarks"><a href="text/one.xhtml">Start</a></nav>
                <nav epub:type="toc"><a href="text/one.xhtml">One</a><a href="text/one.xhtml#b">Later</a>
                <a href="text/two%20b.xhtml">Two</a></nav>
            """,
            one,
            two,
        ).sections
        sections shouldBe listOf(
            EpubText.Section("OEBPS/text/one.xhtml", "One", 8),
            EpubText.Section("OEBPS/text/two b.xhtml", "Two", 10),
        )
    }

    @Test
    fun `reads a book that writes its tags with a prefix`() {
        val (path, contents) = opf("", """<spine toc="ncx">""")
        val prefixed = contents.replace(Regex("<(/?)(?=[a-z])"), "<$1opf:")
        epub(container, path to prefixed, one, two).sections.map { it.path } shouldBe listOf(one.first, two.first)
    }

    @Test
    fun `reads titles from an epub 2 ncx`() {
        val sections = epub(
            container,
            opf("""<item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>""", """<spine toc="ncx">"""),
            "OEBPS/toc.ncx" to """
                <ncx><navMap><navPoint><navLabel><text>First</text></navLabel><content src="text/one.xhtml"/>
                </navPoint></navMap></ncx>
            """,
            one,
            two,
        ).sections
        sections.map { it.title } shouldBe listOf("First", null)
    }

    @Test
    fun `a section that the contents leave out has its first heading as title`() {
        val sections = epub(
            container,
            opf(""),
            "OEBPS/text/one.xhtml" to "<body><h2 class='t'>The <i>first</i>\nstep</h2><h3>Later</h3></body>",
            two,
        ).sections
        sections.map { it.title } shouldBe listOf("The first step", null)
    }

    @Test
    fun `a file that is not an epub has no sections`() {
        epub("a.txt" to "text").sections shouldBe emptyList()
    }

    @Test
    fun `reads what the book says about itself`() {
        val book = epub(
            container,
            "OEBPS/book.opf" to """
                <package><metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                  <dc:title>Deep Work</dc:title><dc:creator>A. One</dc:creator><dc:creator>B. Two</dc:creator>
                  <dc:description>&lt;p&gt;Rules for &lt;b&gt;focus&lt;/b&gt;&lt;/p&gt;</dc:description>
                  <meta name="cover" content="pic"/>
                </metadata><manifest><item id="pic" href="img/c%201.jpg" media-type="image/jpeg"/></manifest></package>
            """,
        )
        book.metadata shouldBe EpubText.Metadata("Deep Work", "A. One, B. Two", "Rules for focus")
        book.coverPath shouldBe "OEBPS/img/c 1.jpg"
    }

    @Test
    fun `falls back to the first image as the cover`() {
        val book = epub(container, opf(""), one, "OEBPS/text/two b.xhtml" to """<p>x</p><img src="../a.png"/>""")
        book.coverPath shouldBe "OEBPS/a.png"
        book.metadata shouldBe EpubText.Metadata(null, null, null)
    }

    @Test
    fun `resolves paths`() {
        EpubText.resolve("a/b/c.xhtml", "../d.png") shouldBe "a/d.png"
        EpubText.resolve("a/b/c.xhtml", "/d.png") shouldBe "d.png"
        EpubText.resolve("a/b/c.xhtml", "#note") shouldBe "a/b/c.xhtml"
        EpubText.resolve("c.xhtml", "../../../e.png") shouldBe "e.png"
        EpubText.resolve("c.xhtml", "100%.png") shouldBe "100%.png"
    }
}
