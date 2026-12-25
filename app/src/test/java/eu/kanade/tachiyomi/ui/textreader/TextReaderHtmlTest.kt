package eu.kanade.tachiyomi.ui.textreader

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.jsoup.Jsoup
import org.junit.jupiter.api.Test

class TextReaderHtmlTest {

    private fun sanitize(html: String) = TextReaderHtml.sanitize(Jsoup.parse(html), "OEBPS/text/ch1.xhtml")

    @Test
    fun `drops everything that could run or load`() {
        val html = sanitize(
            """
            <p onclick="steal()" style="background:url(https://example.com/a)">Text</p>
            <script>steal()</script><style>p{}</style><iframe src="https://example.com"></iframe>
            <a href="javascript:steal()">link</a><object data="a.swf"></object><form><input></form>
            """,
        )
        listOf("steal", "onclick", "style", "script", "iframe", "object", "input", "example.com").forEach {
            html shouldNotContain it
        }
        html shouldContain "<p>Text</p>"
        html shouldContain "link"
    }

    @Test
    fun `keeps anchors and the words around them`() {
        sanitize("""<h2 id="part" class="t">Part <em>one</em></h2>""") shouldBe
            """<h2 id="part" class="t">Part <em>one</em></h2>"""
    }

    @Test
    fun `words of different paragraphs and lines stay apart`() {
        val html = sanitize("<div><p>One</p><p>two</p></div><ul><li>three</li><li>four<br>five</li></ul>")
        TextSearch.textOf(html) shouldBe "One\ntwo\nthree\nfour\nfive"
        sanitize("<p>One</p>\n<p>two</p>") shouldBe "<p>One</p>\n<p>two</p>"
    }

    @Test
    fun `points images and links into the book`() {
        val html = sanitize(
            """
            <img src="../images/a b.png"><svg><image xlink:href="../images/cover.jpg"/></svg>
            <a href="ch2.xhtml#n1">2</a><a href="#n2">note</a><a href="https://example.org/">web</a>
            """,
        )
        html shouldContain "https://appassets.androidplatform.net/OEBPS/images/a%20b.png"
        html shouldContain "https://appassets.androidplatform.net/OEBPS/images/cover.jpg"
        html shouldContain "https://appassets.androidplatform.net/OEBPS/text/ch2.xhtml#n1"
        html shouldContain "https://appassets.androidplatform.net/OEBPS/text/ch1.xhtml#n2"
        html shouldContain "\"https://example.org/\""
        html shouldNotContain "svg"
    }

    @Test
    fun `a url leads back to its path`() {
        val path = "OEBPS/images/a b+c é.png"
        TextReaderHtml.pathOf(TextReaderHtml.urlOf(path)) shouldBe path
        TextReaderHtml.pathOf("https://example.com/a.png") shouldBe null
    }

    @Test
    fun `images of online chapters load through the app`() {
        val page = "https://example.com/novel/1"
        val html = TextReaderHtml.sanitizeOnline(
            Jsoup.parse("""<p>Text</p><img src="blank.gif" data-src="/art/1.png">""", page),
        )
        html shouldNotContain "example.com"
        val path = Jsoup.parse(html).select("img").attr("src").removePrefix(TextReaderHtml.BASE_URL)
        TextReaderHtml.onlineImageOf(path) shouldBe "https://example.com/art/1.png"
        TextReaderHtml.onlineImageOf("OEBPS/art/1.png") shouldBe null
    }
}
