// Adapted from https://github.com/tsundoku-otaku/tsundoku
// Copyright Tsundoku contributors, Apache-2.0
package eu.kanade.tachiyomi.data.track.novelupdates

import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.POST
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.util.asJsoup
import kotlinx.serialization.json.Json
import okhttp3.CacheControl
import okhttp3.FormBody
import okhttp3.Headers
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.jsoup.nodes.Document

/**
 * NovelUpdates has no API, so this reads its pages and sends what its own buttons do, with the cookies the user got by
 * logging in on the site.
 */
class NovelUpdatesApi(
    private val client: OkHttpClient,
    private val json: Json,
) {

    suspend fun search(query: String): List<NovelUpdatesSearchResult> {
        val url = BASE_URL.toHttpUrl().newBuilder()
            .addPathSegments("series-finder/")
            .addQueryParameter("sf", "1")
            .addQueryParameter("sh", query)
            .addQueryParameter("sort", "sdate")
            .addQueryParameter("order", "desc")
            .build()
        return NovelUpdatesParser.parseSearch(getPage(url))
    }

    suspend fun getSeries(url: String): NovelUpdatesSeries {
        return NovelUpdatesParser.parseSeries(getPage(url.toHttpUrl()))
            ?: error("NovelUpdates: couldn't read the series page")
    }

    suspend fun getSeries(id: Long): NovelUpdatesSeries = getSeries("$BASE_URL/series/?p=$id")

    suspend fun getLists(): Map<Long, String> =
        NovelUpdatesParser.parseLists(getPage("$BASE_URL/reading-list/".toHttpUrl()))

    suspend fun moveToList(id: Long, listId: Long) {
        val url = "$BASE_URL/updatelist.php".toHttpUrl().newBuilder()
            .addQueryParameter("sid", id.toString())
            .addQueryParameter("lid", listId.toString())
            .addQueryParameter("act", "move")
            .build()
        client.newCall(GET(url, headers, CacheControl.FORCE_NETWORK)).awaitSuccess().close()

        // The site answers the same way whether or not it moved the series
        check(getSeries(id).listId == listId) { "NovelUpdates: the reading list wasn't updated" }
    }

    suspend fun getProgress(id: Long): Int? = getNotes(id)?.let { NovelUpdatesParser.progressIn(it.notes) }

    /** Progress is a line in the user's own notes, so everything else in them is sent back as it was. */
    suspend fun setProgress(id: Long, chapters: Int) {
        val current = getNotes(id)
        if (current == null && chapters == 0) return
        checkNotNull(current) { "NovelUpdates: couldn't read your notes, so progress wasn't saved" }
        if ((NovelUpdatesParser.progressIn(current.notes) ?: 0) == chapters) return
        postAjax(
            FormBody.Builder()
                .add("action", "wi_rlnotes")
                .add("strSID", id.toString())
                .add("strNotes", NovelUpdatesParser.withProgress(current.notes, chapters))
                .add("strTags", current.tags)
                .build(),
        )
    }

    private suspend fun getNotes(id: Long): NovelUpdatesNotes? {
        val response = postAjax(
            FormBody.Builder()
                .add("action", "wi_notestagsfic")
                .add("strSID", id.toString())
                .build(),
        )
        return NovelUpdatesParser.parseNotes(response, json)
    }

    @IgnorableReturnValue
    private suspend fun postAjax(body: FormBody): String {
        return client.newCall(POST("$BASE_URL/wp-admin/admin-ajax.php", headers, body, CacheControl.FORCE_NETWORK))
            .awaitSuccess()
            .use { it.body.string() }
    }

    private suspend fun getPage(url: HttpUrl): Document {
        return client.newCall(GET(url, headers, CacheControl.FORCE_NETWORK)).awaitSuccess().use { it.asJsoup() }
    }

    private val headers = Headers.headersOf("Referer", "$BASE_URL/")

    companion object {
        const val BASE_URL = "https://www.novelupdates.com"
        const val LOGIN_URL = "$BASE_URL/login/"
    }
}
