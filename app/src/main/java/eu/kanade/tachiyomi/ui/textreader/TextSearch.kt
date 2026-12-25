package eu.kanade.tachiyomi.ui.textreader

import org.jsoup.Jsoup
import org.jsoup.nodes.TextNode
import kotlin.math.roundToInt

/**
 * A place where a book has the words that were looked for.
 *
 * @param start in characters of the text of the section, like [end].
 * @param snippet the words and some of what is around them, which they are at [match] of.
 */
data class TextMatch(
    val section: Int,
    val start: Int,
    val end: Int,
    val snippet: String,
    val match: IntRange,
)

object TextSearch {

    private const val BEFORE = 40
    private const val AFTER = 90

    private const val LETTERS_PER_MINUTE = 1200f
    private const val IDEOGRAPHS_PER_MINUTE = 450f

    private val SPACE = Regex("\\s+")

    /** The text of [html] as the page counts it, which has all of its white space. */
    fun textOf(html: String): String =
        Jsoup.parseBodyFragment(html).body().nodeStream(TextNode::class.java).toList()
            .joinToString("") { it.wholeText }

    /** Null when there is nothing to look for. Line breaks and the shape of quotes make no difference. */
    fun patternOf(query: String): Regex? {
        val words = query.trim().split(SPACE).filter { it.isNotEmpty() }
        if (words.isEmpty()) return null
        val pattern = words.joinToString("\\s+") { word ->
            word.split('\'', '’').joinToString("['’]") { if (it.isEmpty()) "" else Regex.escape(it) }
        }
        return Regex(pattern, RegexOption.IGNORE_CASE)
    }

    fun find(section: Int, text: String, pattern: Regex): Sequence<TextMatch> =
        pattern.findAll(text).map { found ->
            val start = found.range.first
            val end = found.range.last + 1
            val before = text.substring(maxOf(0, start - BEFORE), start)
                .let { if (start > BEFORE) it.substringAfter(' ') else it }
                .replace(SPACE, " ")
                .trimStart()
            val words = found.value.replace(SPACE, " ")
            val after = text.substring(end, minOf(text.length, end + AFTER))
                .let { if (end + AFTER < text.length) it.substringBeforeLast(' ') else it }
                .replace(SPACE, " ")
                .trimEnd()
            TextMatch(section, start, end, before + words + after, before.length until before.length + words.length)
        }

    fun minutesToRead(text: String): Float {
        val ideographs = text.count { Character.isIdeographic(it.code) || it in '\u3040'..'\u30ff' }
        return ideographs / IDEOGRAPHS_PER_MINUTE + (text.length - ideographs) / LETTERS_PER_MINUTE
    }

    fun minutesLeft(minutesToRead: Float, fraction: Float): Int = (minutesToRead * (1 - fraction)).roundToInt()
}
