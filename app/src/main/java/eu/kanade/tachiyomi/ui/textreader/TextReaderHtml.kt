// Adapted from https://github.com/lnreader/lnreader
// Copyright (c) 2021 Rajarshee Chatterjee, MIT
package eu.kanade.tachiyomi.ui.textreader

import mihon.core.archive.EpubText
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode
import org.jsoup.safety.Cleaner
import org.jsoup.safety.Safelist
import java.net.URLEncoder
import java.util.Base64

/** Builds the page the text reader shows. Nothing of a book runs or loads from the network in it. */
object TextReaderHtml {

    /** A host Android reserves for content that apps serve to their own WebViews. */
    const val BASE_URL = "https://appassets.androidplatform.net/"

    /** The font the rest of the app uses for titles. No book is likely to have a file at this place. */
    const val FONT_URL = BASE_URL + "folivai-font/literata.ttf"

    private const val ONLINE_IMAGES = "online-images/"

    private val LAZY_SOURCES = listOf("data-src", "data-lazy-src", "data-original")

    fun urlOf(path: String): String =
        BASE_URL + path.split('/').joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }

    fun pathOf(url: String): String? =
        url.takeIf { it.startsWith(BASE_URL) }?.let { EpubText.resolve("", it.removePrefix(BASE_URL)) }

    /** Without white space between them, the last word of a paragraph and the first of the next would be found as one. */
    private fun separateBlocks(body: Element) {
        body.select("*").filter { it.isBlock || it.normalName() == "br" }.forEach { element ->
            val next = element.nextSibling() ?: return@forEach
            val isSeparated = next is TextNode && next.wholeText.firstOrNull()?.isWhitespace() == true
            if (!isSeparated) element.after(TextNode("\n"))
        }
    }

    /** The body of [document], the file at [path], with only what is needed to read it. */
    fun sanitize(document: Document, path: String): String = sanitize(
        document = document,
        resolveImage = { urlOf(EpubText.resolve(path, it.attr("src"))) },
        resolveLink = { link ->
            val target = link.attr("href")
            val fragment = target.substringAfter('#', "")
            val url = urlOf(EpubText.resolve(path, target))
            if (fragment.isEmpty()) url else "$url#$fragment"
        },
    )

    /** The body of [document], a chapter from the site at its base address. Its images still go through the app. */
    fun sanitizeOnline(document: Document): String {
        document.select("img").forEach { image -> image.attr("src", sourceOf(image)) }
        return sanitize(
            document = document,
            resolveImage = { image ->
                val url = image.absUrl("src")
                BASE_URL + ONLINE_IMAGES + Base64.getUrlEncoder().withoutPadding().encodeToString(url.toByteArray())
            },
            resolveLink = { it.absUrl("href") },
        )
    }

    /** Sites that load images as they scroll into view have a placeholder where the address belongs. */
    fun sourceOf(image: Element): String =
        LAZY_SOURCES.firstNotNullOfOrNull { name -> image.attr(name).trim().ifEmpty { null } }
            ?: image.attr("src").trim()

    fun removeLazySources(image: Element) = LAZY_SOURCES.forEach { image.removeAttr(it) }

    fun onlineImageOf(path: String): String? {
        if (!path.startsWith(ONLINE_IMAGES)) return null
        return Base64.getUrlDecoder().decode(path.removePrefix(ONLINE_IMAGES)).decodeToString()
    }

    private fun sanitize(
        document: Document,
        resolveImage: (Element) -> String,
        resolveLink: (Element) -> String,
    ): String {
        // Covers are often an image inside an svg, which can also hold scripts
        document.select("svg").forEach { svg ->
            svg.select("image").forEach { image ->
                val source = image.attr("xlink:href").ifEmpty { image.attr("href") }
                svg.before(Element("img").attr("src", source))
            }
            svg.remove()
        }
        document.select("img[src]").forEach { image ->
            if (!image.attr("src").startsWith("data:")) image.attr("src", resolveImage(image))
        }
        document.select("a[href]").forEach { link ->
            if (!HAS_SCHEME.containsMatchIn(link.attr("href"))) link.attr("href", resolveLink(link))
        }
        val clean = Cleaner(SAFELIST).clean(document)
        clean.outputSettings().prettyPrint(false)
        separateBlocks(clean.body())
        return clean.body().html()
    }

    /**
     * @param found characters to point out and start at, before [anchor] and [fraction].
     * @param nextLabel text of the button after the text, or null to leave it out.
     */
    fun page(
        body: String,
        style: String,
        fraction: Float,
        anchor: String?,
        found: IntRange?,
        nextLabel: String?,
        nonce: String,
    ): String {
        val next = nextLabel?.let { """<button id="reader-next">${escape(it)}</button>""" }.orEmpty()
        return """
            <!DOCTYPE html>
            <html style="${escape(style)}">
            <head>
            <meta charset="utf-8">
            <meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1">
            <meta http-equiv="Content-Security-Policy" content="default-src 'none'; img-src $BASE_URL data:; font-src $FONT_URL; style-src 'unsafe-inline'; script-src 'nonce-$nonce'">
            <style>$CSS</style>
            </head>
            <body data-fraction="$fraction" data-anchor="${escape(anchor.orEmpty())}" data-found="${found?.let {
            "${it.first},${it.last + 1}"
        }.orEmpty()}">
            <main>$body</main>
            $next
            <script nonce="$nonce">$SCRIPT</script>
            </body>
            </html>
        """.trimIndent()
    }

    private fun escape(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    private val HAS_SCHEME = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:")

    private val SAFELIST = Safelist.relaxed()
        .addTags(
            "article", "aside", "bdi", "bdo", "center", "del", "details", "figcaption", "figure", "footer", "header",
            "hr", "ins", "kbd", "main", "mark", "rp", "rt", "ruby", "s", "samp", "section", "summary", "time", "tt",
            "var", "wbr",
        )
        .addAttributes(":all", "class", "dir", "id", "lang", "title")
        .addAttributes("ol", "reversed", "start", "type")
        .addAttributes("li", "value")
        .addAttributes("p", "align")
        .addAttributes("td", "align", "valign")
        .addAttributes("th", "align", "valign")
        .addProtocols("img", "src", "data")

    private const val CSS = """
        @font-face { font-family: Literata; src: url('$FONT_URL'); font-weight: 200 900; }
        html { overflow-x: hidden; word-wrap: break-word; }
        body {
          margin: 0;
          padding: 24px var(--reader-margin) 40px;
          font-size: var(--reader-font-size);
          line-height: var(--reader-line-height);
          font-family: var(--reader-font);
          text-align: var(--reader-align);
          color: var(--reader-text);
          background-color: var(--reader-background);
          -webkit-tap-highlight-color: transparent;
        }
        ::selection { color: var(--reader-background); background-color: var(--reader-accent); }
        a { color: var(--reader-accent); }
        hr { margin: 20px 0; }
        sup { line-height: 0.1em; }
        img { display: block; margin: 0 auto; width: auto; height: auto; max-width: 100%; }
        pre { white-space: pre-wrap; }
        table { display: block; overflow-x: auto; border-collapse: collapse; }
        td, th { padding: 10px; border: 1px solid; }
        mark[data-highlight] { color: inherit; }
        mark[data-found] { color: var(--reader-background); background: var(--reader-accent); border-radius: 3px; }
        mark[data-spoken] {
          color: inherit; background: none;
          text-decoration: underline; text-decoration-color: var(--reader-accent); text-decoration-thickness: 2px;
        }
        #reader-next {
          display: block; width: 100%; min-height: 48px; margin-top: 40px; padding: 12px;
          border: 1px solid var(--reader-accent); border-radius: 24px;
          background: transparent; color: var(--reader-accent); font: inherit;
        }
    """

    /** Places in the text are counted in characters of [main], which marks around the text don't change. */
    private const val SCRIPT = """
        (function () {
          var root = document.scrollingElement;
          var main = document.querySelector('main');
          var BLOCKS = 'p,li,h1,h2,h3,h4,h5,h6,blockquote,td,th,dt,dd,pre,figcaption,div,section,article';
          var ready = false;
          var pending = 0;
          function distance() { return root.scrollHeight - window.innerHeight; }
          function clamp(value) { return Math.min(1, Math.max(0, value)); }
          function fraction() { return distance() <= 1 ? 1 : clamp(root.scrollTop / distance()); }
          function report() { pending = 0; if (ready) Reader.onProgress(fraction()); }
          function moveTo(value) { root.scrollTop = value * Math.max(0, distance()); }
          function textNodes() {
            var walker = document.createTreeWalker(main, NodeFilter.SHOW_TEXT);
            var nodes = [];
            while (walker.nextNode()) nodes.push(walker.currentNode);
            return nodes;
          }
          function offsetOf(container, offset) {
            if (!main.contains(container)) return main.textContent.length;
            var before = document.createRange();
            before.selectNodeContents(main);
            before.setEnd(container, offset);
            return before.toString().length;
          }
          function wrap(start, end, create) {
            var position = 0;
            textNodes().forEach(function (node) {
              var length = node.length;
              var from = Math.max(start - position, 0);
              var to = Math.min(end - position, length);
              position += length;
              if (from >= to || !node.data.trim()) return;
              if (to < length) node.splitText(to);
              var part = from > 0 ? node.splitText(from) : node;
              var mark = create();
              part.parentNode.insertBefore(mark, part);
              mark.appendChild(part);
            });
          }
          function unwrap(selector) {
            document.querySelectorAll(selector).forEach(function (mark) {
              while (mark.firstChild) mark.parentNode.insertBefore(mark.firstChild, mark);
              mark.remove();
            });
            main.normalize();
          }
          function squash(text) { return text.replace(/\s+/g, ''); }
          function locate(highlight) {
            var text = main.textContent;
            var quote = squash(highlight.quote);
            if (squash(text.slice(highlight.start, highlight.end)) === quote) return [highlight.start, highlight.end];
            var places = [];
            for (var i = 0; i < text.length; i++) if (/\S/.test(text[i])) places.push(i);
            var found = squash(text).indexOf(quote);
            return found < 0 ? null : [places[found], places[found + quote.length - 1] + 1];
          }
          window.paintHighlights = function () {
            unwrap('mark[data-highlight]');
            JSON.parse(Reader.highlights()).forEach(function (highlight) {
              var place = locate(highlight);
              if (!place) return;
              wrap(place[0], place[1], function () {
                var mark = document.createElement('mark');
                mark.id = 'highlight-' + highlight.id;
                mark.dataset.highlight = highlight.id;
                mark.style.backgroundColor = highlight.color;
                return mark;
              });
            });
          };
          window.takeSelection = function () {
            var selection = window.getSelection();
            var quote = selection.toString().trim();
            if (!quote) return null;
            var selected = selection.getRangeAt(0);
            var top = selected.getBoundingClientRect().top + root.scrollTop;
            var result = {
              start: offsetOf(selected.startContainer, selected.startOffset),
              end: offsetOf(selected.endContainer, selected.endOffset),
              quote: quote,
              fraction: clamp(top / Math.max(1, distance()))
            };
            selection.removeAllRanges();
            return result;
          };
          window.passages = function () {
            var position = 0;
            var blocks = [];
            textNodes().forEach(function (node) {
              var element = node.parentElement.closest(BLOCKS) || main;
              var last = blocks[blocks.length - 1];
              if (last && last.element === element) last.text += node.data;
              else blocks.push({ element: element, start: position, text: node.data });
              position += node.length;
            });
            var result = [];
            blocks.forEach(function (block) {
              if (block.element !== main && block.element.getBoundingClientRect().bottom < 0) return;
              var sentence = /[^.!?…。！？]+[.!?…。！？]*["'”’)\]]*\s*/g;
              var match;
              while ((match = sentence.exec(block.text))) {
                if (!/[^\s\W]|[^\x00-\x7F]/.test(match[0])) continue;
                var start = block.start + match.index;
                result.push({ start: start, end: start + match[0].length, text: match[0].trim() });
              }
            });
            return result;
          };
          window.showSpoken = function (start, end) {
            unwrap('mark[data-spoken]');
            var first = null;
            wrap(start, end, function () {
              var mark = document.createElement('mark');
              mark.dataset.spoken = '';
              first = first || mark;
              return mark;
            });
            if (!first) return;
            var box = first.getBoundingClientRect();
            if (box.top < 0 || box.bottom > window.innerHeight * 0.75) {
              window.scrollBy({ top: box.top - window.innerHeight * 0.2, behavior: 'smooth' });
            }
          };
          window.hideSpoken = function () { unwrap('mark[data-spoken]'); };
          window.applyStyle = function (style) {
            var place = fraction();
            document.documentElement.style.cssText = style;
            moveTo(place);
          };
          window.turnPage = function (direction) {
            window.scrollBy({ top: direction * window.innerHeight * 0.9, behavior: 'smooth' });
          };
          window.addEventListener('scroll', function () {
            if (!pending) pending = setTimeout(report, 150);
          }, { passive: true });
          window.addEventListener('load', function () {
            window.paintHighlights();
            var anchor = document.body.dataset.anchor;
            var target = anchor && document.getElementById(anchor);
            var found = document.body.dataset.found;
            if (found) {
              wrap(+found.split(',')[0], +found.split(',')[1], function () {
                var mark = document.createElement('mark');
                mark.dataset.found = '';
                target = target || mark;
                return mark;
              });
            }
            if (target) {
              target.scrollIntoView({ block: target.matches('mark') ? 'center' : 'start' });
            } else {
              moveTo(parseFloat(document.body.dataset.fraction));
            }
            ready = true;
            report();
            Reader.onReady();
          });
          document.addEventListener('click', function (event) {
            if (event.target.closest('#reader-next')) { Reader.onNext(); return; }
            if (event.target.closest('a[href], summary')) return;
            if (String(window.getSelection())) return;
            var mark = event.target.closest('mark[data-highlight]');
            if (mark) Reader.onHighlight(mark.dataset.highlight); else Reader.onTap();
          });
        })();
    """
}
