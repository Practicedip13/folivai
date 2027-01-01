package eu.kanade.tachiyomi.data.track.novellist

import eu.kanade.tachiyomi.network.POST
import eu.kanade.tachiyomi.network.jsonMime
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Cookie
import okhttp3.Headers
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import okio.ByteString.Companion.decodeBase64
import tachiyomi.core.common.preference.Preference
import java.io.IOException
import java.net.URLDecoder
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** The login the user made on the site, taken over from its cookies and renewed the way the site does. */
class NovelListSession(
    client: OkHttpClient,
    private val json: Json,
    private val tokensPreference: Preference<String>,
    private val onExpired: () -> Unit,
    private val clock: Clock = Clock.System,
) {

    // Sending a used refresh token a second time can end the whole login, so it's never repeated behind our back
    private val tokenClient = client.newBuilder().retryOnConnectionFailure(false).build()

    /** @return whether [cookies] had a login. */
    fun takeOver(cookies: List<Cookie>): Boolean {
        val value = cookies.find { it.name == COOKIE }?.value
            ?: cookies.filter(::isSessionCookie)
                .sortedBy { it.name.substringAfter('.').toInt() }
                .joinToString("") { it.value }
        val tokens = try {
            val session = if (value.startsWith(BASE64_PREFIX)) {
                value.removePrefix(BASE64_PREFIX).decodeBase64()?.utf8().orEmpty()
            } else {
                URLDecoder.decode(value, "UTF-8")
            }
            json.decodeFromString<Tokens>(session)
        } catch (_: IllegalArgumentException) {
            return false
        }
        tokensPreference.set(json.encodeToString(tokens))
        return true
    }

    fun clear() = tokensPreference.delete()

    /** Adds the token to requests, and renews it when it is or turns out to be expired. */
    val interceptor = Interceptor { chain ->
        val token = getAccessToken(rejected = null)
        val response = chain.proceed(chain.request().newBuilder().header("Authorization", "Bearer $token").build())
        if (response.code != 401) return@Interceptor response

        response.close()
        val newToken = getAccessToken(rejected = token)
        chain.proceed(chain.request().newBuilder().header("Authorization", "Bearer $newToken").build())
    }

    @Synchronized
    private fun getAccessToken(rejected: String?): String {
        val tokens = tokensPreference.get()
            .takeIf { it.isNotEmpty() }
            ?.let { json.decodeFromString<Tokens>(it) }
            ?: throw loginExpired()
        val isExpired = clock.now() >= Instant.fromEpochSeconds(tokens.expiresAt) - RENEW_AHEAD
        if (tokens.accessToken != rejected && !isExpired) return tokens.accessToken

        val body = json.encodeToString(Renewal(tokens.refreshToken)).toRequestBody(jsonMime)
        return tokenClient.newCall(POST(TOKEN_URL, TOKEN_HEADERS, body)).execute().use { response ->
            when {
                response.isSuccessful -> {
                    val renewed = json.decodeFromString<Tokens>(response.body.string())
                    tokensPreference.set(json.encodeToString(renewed))
                    renewed.accessToken
                }
                response.code == 400 || response.code == 401 || response.code == 403 -> {
                    clear()
                    onExpired()
                    throw loginExpired()
                }
                else -> throw IOException("NovelList: could not renew the login (${response.code})")
            }
        }
    }

    private fun loginExpired() = IOException("NovelList: log in again in Settings")

    @Serializable
    private data class Tokens(
        @SerialName("access_token") val accessToken: String,
        @SerialName("refresh_token") val refreshToken: String,
        @SerialName("expires_at") val expiresAt: Long,
    )

    @Serializable
    private data class Renewal(@SerialName("refresh_token") val refreshToken: String)

    companion object {
        private const val COOKIE = "novellist"
        private const val BASE64_PREFIX = "base64-"
        private val RENEW_AHEAD = 5.minutes

        private const val TOKEN_URL =
            "https://yionrsulvvpfmzmbmami.supabase.co/auth/v1/token?grant_type=refresh_token"

        // Names the site to its login service and is in every page it serves, so it isn't a secret
        private const val SITE_KEY =
            "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9." +
                "eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6Inlpb25yc3VsdnZwZm16bWJtYW1pIiwicm9sZSI6ImFub24i" +
                "LCJpYXQiOjE3MTk5ODg0MTMsImV4cCI6MjAzNTU2NDQxM30." +
                "EW3C9NhuFu6TvZuYJ8B29HqeW35hH3BujR0sGRa9Ej0"
        private val TOKEN_HEADERS = Headers.headersOf("apikey", SITE_KEY)

        private val sessionCookie = Regex("""$COOKIE(\.\d+)?""")

        /** The session is split over several cookies when it's too long for one. */
        fun isSessionCookie(cookie: Cookie): Boolean = sessionCookie.matches(cookie.name)
    }
}
