// Adapted from https://github.com/tsundoku-otaku/tsundoku
// Copyright Tsundoku contributors, Apache-2.0
package eu.kanade.tachiyomi.data.track.novelupdates

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

/** A series page, with where the logged in user keeps it. */
data class NovelUpdatesSeries(
    val id: Long,
    /** Null while the series is on none of the user's lists. */
    val listId: Long?,
    val listName: String?,
)

data class NovelUpdatesSearchResult(
    /** Null when the page left it out, so it has to be read from the series page. */
    val id: Long?,
    val title: String,
    val url: String,
    val coverUrl: String,
    val summary: String,
)

data class NovelUpdatesNotes(val notes: String, val tags: String)

object NovelUpdatesParser {

    private val shortlinkId = Regex("""[?&]p=(\d+)""")
    private val activityId = Regex("""seriesid=(\d+)""")
    private val listId = Regex("""list=(\d+)""")
    private val searchId = Regex("""sid(\d+)""")
    private val progress = Regex("""total\s+chapters\s+read:\s*(\d+)""", RegexOption.IGNORE_CASE)

    fun parseSeries(document: Document): NovelUpdatesSeries? {
        val id = document.selectFirst("link[rel=shortlink]")?.attr("href")?.firstNumber(shortlinkId)
            ?: document.selectFirst("a[href*=activity-stats]")?.attr("href")?.firstNumber(activityId)
            ?: document.selectFirst("input#mypostid")?.attr("value")?.toLongOrNull()
            ?: return null

        val panel = document.selectFirst("div.sticon")
        val listLink = panel
            ?.takeIf { it.selectFirst("img[src*=addme.png]") == null }
            ?.selectFirst("span.sttitle a")
        val currentListId = listLink?.attr("href")?.firstNumber(listId)
        return NovelUpdatesSeries(
            id = id,
            listId = currentListId,
            listName = listLink?.text()?.trim()?.takeIf { currentListId != null && it.isNotEmpty() },
        )
    }

    /** The user's lists by id. They can be renamed and added to, so their names decide what they are for. */
    fun parseLists(document: Document): Map<Long, String> {
        val fromMenu = document.select("div#cssmenu li a[href*=list=]")
            .mapNotNull { link -> link.attr("href").firstNumber(listId)?.let { it to link.text().trim() } }
        val lists = fromMenu.ifEmpty {
            document.select("div.sticon select.stmove option")
                .mapNotNull { option -> option.attr("value").toLongOrNull()?.let { it to option.text().trim() } }
        }
        return lists.filter { it.second.isNotEmpty() }.toMap()
    }

    fun parseSearch(document: Document): List<NovelUpdatesSearchResult> {
        return document.select("div.search_main_box_nu").mapNotNull { box ->
            val link = box.selectFirst(".search_title a") ?: return@mapNotNull null
            NovelUpdatesSearchResult(
                id = box.selectFirst("span[id^=sid]")?.id()?.firstNumber(searchId),
                title = link.text().trim(),
                url = link.absUrl("href").ifEmpty { link.attr("href") },
                coverUrl = box.selectFirst(".search_img_nu img")?.absUrl("src").orEmpty(),
                summary = box.selectFirst(".search_body_nu")?.summaryText().orEmpty(),
            )
        }
    }

    /**
     * The notes the user keeps on a series, or null if [response] isn't the notes at all, so that whoever is about to
     * save new ones doesn't wipe the ones it failed to read.
     */
    fun parseNotes(response: String, json: Json): NovelUpdatesNotes? {
        // WordPress may print a 0 after the answer
        val start = response.indexOf('{')
        val end = response.lastIndexOf('}')
        if (start < 0 || end < start) return null
        val answer = try {
            json.parseToJsonElement(response.substring(start, end + 1)) as? JsonObject
        } catch (_: IllegalArgumentException) {
            null
        }
        if (answer == null || "notes" !in answer) return null
        return NovelUpdatesNotes(notes = answer.text("notes"), tags = answer.text("tags"))
    }

    fun progressIn(notes: String): Int? = progress.find(notes)?.groupValues?.get(1)?.toIntOrNull()

    fun withProgress(notes: String, chapters: Int): String {
        val line = "total chapters read: $chapters"
        return when {
            progress.containsMatchIn(notes) -> progress.replaceFirst(notes, line)
            notes.isBlank() -> line
            else -> "$notes<br/>$line"
        }
    }

    fun statusOf(listId: Long, listName: String?): Long {
        if (listName != null) return statusNamed(listName) ?: NovelUpdates.READING
        return DEFAULT_LISTS[listId] ?: NovelUpdates.READING
    }

    /** The list to keep a series with [status] on, or null if the user has none for it. */
    fun listFor(status: Long, lists: Map<Long, String>): Long? {
        if (lists.isEmpty()) return DEFAULT_LISTS.entries.first { it.value == status }.key
        return lists.entries.firstOrNull { statusNamed(it.value) == status }?.key
            ?: READING_LIST.takeIf { status == NovelUpdates.READING }
    }

    private fun statusNamed(name: String): Long? = when {
        name.contains("plan", ignoreCase = true) -> NovelUpdates.PLAN_TO_READ
        name.contains("complete", ignoreCase = true) || name.contains("finished", ignoreCase = true) ->
            NovelUpdates.COMPLETED
        name.contains("hold", ignoreCase = true) || name.contains("pause", ignoreCase = true) -> NovelUpdates.ON_HOLD
        name.contains("drop", ignoreCase = true) -> NovelUpdates.DROPPED
        name.contains("reading", ignoreCase = true) -> NovelUpdates.READING
        else -> null
    }

    private fun Element.summaryText(): String {
        val body = clone()
        body.select(".search_title, .search_stats, .search_genre, .search_ratings").remove()
        return body.text()
            .replace("... more>>", "")
            .replace("<<less", "")
            .replace(Regex("\\s+"), " ")
            // Left over when the page doesn't escape the link after the text
            .trim(' ', '<')
    }

    private fun String.firstNumber(regex: Regex): Long? = regex.find(this)?.groupValues?.get(1)?.toLongOrNull()

    private fun JsonObject.text(key: String): String = (get(key) as? JsonPrimitive)?.contentOrNull.orEmpty()

    private const val READING_LIST = 0L

    /** What the lists of a new account are for, in case their names couldn't be read. */
    private val DEFAULT_LISTS = mapOf(
        READING_LIST to NovelUpdates.READING,
        1L to NovelUpdates.COMPLETED,
        2L to NovelUpdates.PLAN_TO_READ,
        3L to NovelUpdates.ON_HOLD,
        4L to NovelUpdates.DROPPED,
    )
}
