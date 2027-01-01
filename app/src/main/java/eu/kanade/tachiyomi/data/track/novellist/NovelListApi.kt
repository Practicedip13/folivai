// Adapted from https://github.com/tsundoku-otaku/tsundoku
// Copyright Tsundoku contributors, Apache-2.0
package eu.kanade.tachiyomi.data.track.novellist

import eu.kanade.tachiyomi.network.DELETE
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.HttpException
import eu.kanade.tachiyomi.network.POST
import eu.kanade.tachiyomi.network.PUT
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.network.jsonMime
import eu.kanade.tachiyomi.network.parseAs
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody

/** What it offers is described at [BASE_URL]/openapi.json */
class NovelListApi(
    private val client: OkHttpClient,
    sessionInterceptor: Interceptor,
    private val json: Json,
) {

    private val authClient = client.newBuilder().addInterceptor(sessionInterceptor).build()

    suspend fun search(query: String): List<NovelListNovel> {
        val body = json.encodeToString(NovelListFilter(query)).toRequestBody(jsonMime)
        return with(json) {
            client.newCall(POST("$BASE_URL/novels/filter", body = body)).awaitSuccess()
                .parseAs<List<NovelListNovel>?>()
                .orEmpty()
        }
    }

    suspend fun getCurrentUser(): NovelListUser = with(json) {
        authClient.newCall(GET("$BASE_URL/users/current")).awaitSuccess().parseAs()
    }

    /** @return null if the novel isn't on the user's reading list. */
    suspend fun findEntry(novelId: String): NovelListEntry? = try {
        with(json) { authClient.newCall(GET(entryUrl(novelId))).awaitSuccess().parseAs<NovelListEntry>() }
            .takeIf { it.status != UNKNOWN_STATUS }
    } catch (e: HttpException) {
        if (e.code == 404) null else throw e
    }

    /** Adds the novel to the reading list if it isn't there yet. */
    suspend fun saveEntry(novelId: String, entry: NovelListEntry) {
        val body = json.encodeToString(entry).toRequestBody(jsonMime)
        authClient.newCall(PUT(entryUrl(novelId), body = body)).awaitSuccess().close()
    }

    suspend fun deleteEntry(novelId: String) {
        authClient.newCall(DELETE(entryUrl(novelId))).awaitSuccess().close()
    }

    private fun entryUrl(novelId: String) = "$BASE_URL/users/current/reading-list/$novelId"

    companion object {
        const val SITE_URL = "https://www.novellist.co"
        const val LOGIN_URL = "$SITE_URL/sign-in"
        private const val BASE_URL = "https://novellist-be-960019704910.asia-east1.run.app/api"
        private const val UNKNOWN_STATUS = "UNKNOWN"
    }
}

@Serializable
data class NovelListFilter(@SerialName("title_search_query") val query: String)

@Serializable
data class NovelListNovel(
    val id: String,
    val slug: String,
    @SerialName("english_title") val englishTitle: String = "",
    @SerialName("raw_title") val rawTitle: String = "",
    val description: String = "",
    val status: String = "",
    val language: String = "",
    @SerialName("cover_image_link") val coverUrl: String = "",
    @SerialName("chapter_count") val chapterCount: Long? = null,
)

@Serializable
data class NovelListUser(@SerialName("user_id") val id: String, val username: String)

@Serializable
data class NovelListEntry(
    val status: String,
    @SerialName("chapter_count") val chaptersRead: Int,
    val rating: Double? = null,
    val note: String? = null,
)
