package eu.kanade.tachiyomi.source.book.dropbox

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.BuildConfig
import eu.kanade.tachiyomi.data.oauth.OAuthSession
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.await
import eu.kanade.tachiyomi.network.jsonMime
import eu.kanade.tachiyomi.source.book.BookPreferences
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.File
import java.io.IOException
import kotlin.time.Duration

/** The parts of the Dropbox API the app uses. It only ever reads. */
@Inject
@SingleIn(AppScope::class)
class DropboxApi(
    networkHelper: NetworkHelper,
    private val json: Json,
    private val preferences: BookPreferences,
) {

    val session = OAuthSession(
        client = networkHelper.client,
        json = json,
        config = OAuthSession.Config(
            serviceName = "Dropbox",
            clientId = BuildConfig.DROPBOX_APP_KEY,
            // The link the mobile SDKs of Dropbox use too, which needs no setup on its site
            redirectUri = "db-${BuildConfig.DROPBOX_APP_KEY}://2/token",
            authorizeUrl = "https://www.dropbox.com/oauth2/authorize",
            tokenUrl = "https://api.dropboxapi.com/oauth2/token",
            scope = "account_info.read files.metadata.read files.content.read",
            extraParameters = mapOf("token_access_type" to "offline"),
        ),
        tokensPreference = preferences.dropboxTokens,
        pendingPreference = preferences.dropboxPendingLogin,
        onExpired = { preferences.dropboxAccountName.delete() },
    )

    private val client by lazy {
        networkHelper.client.newBuilder()
            // A large book can take longer than any request for a page
            .callTimeout(Duration.ZERO)
            .addInterceptor(session.interceptor)
            .build()
    }

    suspend fun getAccountName(): String =
        call<DropboxAccount>("users/get_current_account", arguments = null).name.displayName

    suspend fun listFolder(path: String): DropboxListResult = call(
        "files/list_folder",
        buildJsonObject {
            put("path", path)
            put("recursive", true)
            put("limit", 2000)
        },
    )

    suspend fun continueListing(cursor: String): DropboxListResult =
        call("files/list_folder/continue", buildJsonObject { put("cursor", cursor) })

    /** Saves the file with [id] to [target]. @return the version that was saved. */
    suspend fun download(id: String, target: File): String {
        val request = Request.Builder()
            .url("$CONTENT_URL/files/download")
            .header("Dropbox-API-Arg", buildJsonObject { put("path", id) }.toString())
            .post(ByteArray(0).toRequestBody())
            .build()
        return client.newCall(request).await().use { response ->
            response.requireSuccess()
            val metadata = response.header("Dropbox-API-Result")
                ?: throw IOException("Dropbox: the download has no details")
            response.body.byteStream().use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                    }
                }
            }
            json.decodeFromString<DropboxEntry>(metadata).rev
        }
    }

    private suspend inline fun <reified T> call(endpoint: String, arguments: JsonObject?): T {
        val request = Request.Builder()
            .url("$API_URL/$endpoint")
            .post((arguments?.toString() ?: "null").toRequestBody(jsonMime))
            .build()
        return client.newCall(request).await().use { response ->
            response.requireSuccess()
            json.decodeFromString<T>(response.body.string())
        }
    }

    private fun Response.requireSuccess() {
        if (isSuccessful) return
        val summary = body.string().take(MAX_ERROR_LENGTH)
        throw DropboxException(code, "Dropbox: $summary ($code)")
    }

    private companion object {
        const val API_URL = "https://api.dropboxapi.com/2"
        const val CONTENT_URL = "https://content.dropboxapi.com/2"
        const val MAX_ERROR_LENGTH = 200
    }
}

/** @param code 409 when the request was understood but can't be done, such as for a folder that doesn't exist. */
class DropboxException(val code: Int, message: String) : IOException(message)
