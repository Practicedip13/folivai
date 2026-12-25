package eu.kanade.tachiyomi.data.oauth

import eu.kanade.tachiyomi.network.POST
import eu.kanade.tachiyomi.util.PkceUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import tachiyomi.core.common.preference.Preference
import java.io.IOException
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * A login on the site of a service, which hands back tokens instead of a password. Uses PKCE, since an app can't keep a
 * secret of its own.
 */
class OAuthSession(
    client: OkHttpClient,
    private val json: Json,
    private val config: Config,
    private val tokensPreference: Preference<String>,
    private val pendingPreference: Preference<String>,
    private val onExpired: () -> Unit = {},
    private val clock: Clock = Clock.System,
) {

    /**
     * @param clientId what the service knows the app by, empty while it isn't registered there.
     * @param issuer what the service has to call itself when it sends the user back, if it does.
     */
    data class Config(
        val serviceName: String,
        val clientId: String,
        val redirectUri: String,
        val authorizeUrl: String,
        val tokenUrl: String,
        val scope: String,
        val extraParameters: Map<String, String> = emptyMap(),
        val issuer: String? = null,
    )

    // Sending a used refresh token a second time can end the whole login, so it's never repeated behind our back
    private val tokenClient = client.newBuilder().retryOnConnectionFailure(false).build()

    val isConfigured: Boolean get() = config.clientId.isNotEmpty()

    /** @return the page to log in on. What [finish] needs is stored, as the app may be closed until it comes back. */
    fun start(): HttpUrl {
        check(isConfigured) { "${config.serviceName} has no client id" }
        val codes = PkceUtil.generateS256Codes()
        val pending = PendingLogin(state = PkceUtil.generateCodeVerifier(), verifier = codes.codeVerifier)
        pendingPreference.set(json.encodeToString(pending))

        return config.authorizeUrl.toHttpUrl().newBuilder()
            .addQueryParameter("client_id", config.clientId)
            .addQueryParameter("redirect_uri", config.redirectUri)
            .addQueryParameter("response_type", "code")
            .addQueryParameter("scope", config.scope)
            .addQueryParameter("state", pending.state)
            .addQueryParameter("code_challenge", codes.codeChallenge)
            .addQueryParameter("code_challenge_method", "S256")
            .apply { config.extraParameters.forEach { (name, value) -> addQueryParameter(name, value) } }
            .build()
    }

    /** @param result the parameters the service sent the user back with. */
    suspend fun finish(result: Map<String, String?>) {
        val pending = pendingPreference.get()
            .takeIf { it.isNotEmpty() }
            ?.let { json.decodeFromString<PendingLogin>(it) }
        // Any app can open the link back, so it only counts as an answer to a login that was started here
        if (pending == null || result["state"] != pending.state) {
            throw IOException("${config.serviceName}: this login was not started here")
        }
        pendingPreference.delete()

        result["error"]?.let { throw IOException("${config.serviceName}: ${result["error_description"] ?: it}") }
        val issuer = result["iss"]
        if (config.issuer != null && issuer != null && issuer != config.issuer) {
            throw IOException("${config.serviceName}: the login came from somewhere else")
        }
        val code = result["code"] ?: throw IOException("${config.serviceName}: the login was not completed")

        withContext(Dispatchers.IO) {
            val form = FormBody.Builder()
                .add("grant_type", "authorization_code")
                .add("code", code)
                .add("redirect_uri", config.redirectUri)
                .add("code_verifier", pending.verifier)
                .add("client_id", config.clientId)
                .build()
            tokenClient.newCall(POST(config.tokenUrl, body = form)).execute().use { response ->
                if (!response.isSuccessful) throw IOException("${config.serviceName}: login failed (${response.code})")
                val _ = save(response, refreshToken = null)
            }
        }
    }

    fun clear() {
        tokensPreference.delete()
        pendingPreference.delete()
    }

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
        if (tokens.accessToken != rejected && !tokens.isExpired()) return tokens.accessToken

        val refreshToken = tokens.refreshToken ?: throw expire()
        val form = FormBody.Builder()
            .add("grant_type", "refresh_token")
            .add("refresh_token", refreshToken)
            .add("client_id", config.clientId)
            .build()
        return tokenClient.newCall(POST(config.tokenUrl, body = form)).execute().use { response ->
            when {
                response.isSuccessful -> save(response, refreshToken).accessToken
                response.code == 400 || response.code == 401 -> throw expire()
                else -> throw IOException("${config.serviceName}: could not renew the login (${response.code})")
            }
        }
    }

    /** @param refreshToken the one to keep if [response] has no new one. */
    private fun save(response: Response, refreshToken: String?): Tokens {
        val received = json.decodeFromString<TokenResponse>(response.body.string())
        val tokens = Tokens(
            accessToken = received.accessToken,
            refreshToken = received.refreshToken ?: refreshToken,
            expiresAt = (clock.now() + received.expiresIn.seconds).toEpochMilliseconds(),
        )
        tokensPreference.set(json.encodeToString(tokens))
        return tokens
    }

    private fun expire(): IOException {
        clear()
        onExpired()
        return loginExpired()
    }

    private fun loginExpired() = IOException("${config.serviceName}: log in again in Settings")

    private fun Tokens.isExpired() =
        clock.now() >= Instant.fromEpochMilliseconds(expiresAt) - RENEW_AHEAD

    @Serializable
    private data class PendingLogin(val state: String, val verifier: String)

    @Serializable
    private data class Tokens(val accessToken: String, val refreshToken: String?, val expiresAt: Long)

    @Serializable
    private data class TokenResponse(
        @SerialName("access_token") val accessToken: String,
        @SerialName("refresh_token") val refreshToken: String? = null,
        @SerialName("expires_in") val expiresIn: Long,
    )

    private companion object {
        val RENEW_AHEAD = 5.minutes
    }
}
