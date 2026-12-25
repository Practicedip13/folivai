package eu.kanade.tachiyomi.data.oauth

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.InMemoryPreferenceStore
import java.io.IOException
import java.security.MessageDigest
import java.util.Base64
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

class OAuthSessionTest {

    private var now = Instant.fromEpochSeconds(1_800_000_000)
    private val requests = mutableListOf<Request>()
    private var respond: (Request) -> Pair<Int, String> = { 200 to tokens("access-1", "refresh-1") }
    private var expirations = 0

    private val client = OkHttpClient.Builder()
        .addInterceptor { chain ->
            requests += chain.request()
            val (code, body) = respond(chain.request())
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("")
                .body(body.toResponseBody())
                .build()
        }
        .build()

    private val tokensPreference = InMemoryPreferenceStore.InMemoryPreference("tokens", null, "")
    private val pendingPreference = InMemoryPreferenceStore.InMemoryPreference("pending", null, "")

    private fun session() = OAuthSession(
        client = client,
        json = Json { ignoreUnknownKeys = true },
        config = OAuthSession.Config(
            serviceName = "Test",
            clientId = "client",
            redirectUri = "folivai://test",
            authorizeUrl = "https://example.org/authorize",
            tokenUrl = "https://example.org/token",
            scope = "a b",
            issuer = "https://example.org",
        ),
        tokensPreference = tokensPreference,
        pendingPreference = pendingPreference,
        onExpired = { expirations++ },
        clock = object : Clock {
            override fun now() = this@OAuthSessionTest.now
        },
    )

    private fun tokens(access: String, refresh: String?) =
        """{"access_token":"$access",${refresh?.let { "\"refresh_token\":\"$it\"," }.orEmpty()}"expires_in":14400}"""

    private fun Request.form() = (body as FormBody).let { form ->
        (0 until form.size).associate { form.name(it) to form.value(it) }
    }

    private suspend fun OAuthSession.login() {
        finish(mapOf("state" to start().queryParameter("state"), "code" to "code", "iss" to "https://example.org"))
    }

    private fun OAuthSession.request(): Response =
        client.newBuilder().apply { interceptors().add(0, interceptor) }.build()
            .newCall(Request.Builder().url("https://example.org/api").build())
            .execute()

    @Test
    fun `logs in with a code that only this device can redeem`() = runTest {
        val url = session().start()
        // A new session, as the app may have been closed while the user was in the browser
        session().finish(mapOf("state" to url.queryParameter("state"), "code" to "the-code"))

        val form = requests.single().form()
        form["code"] shouldBe "the-code"
        form["redirect_uri"] shouldBe "folivai://test"
        val digest = MessageDigest.getInstance("SHA-256").digest(form.getValue("code_verifier").toByteArray())
        url.queryParameter("code_challenge") shouldBe Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
        url.queryParameter("scope") shouldBe "a b"
    }

    @Test
    fun `refuses answers it did not ask for`() = runTest {
        val session = session()
        shouldThrow<IOException> { session.finish(mapOf("state" to "x", "code" to "y")) }

        val state = session.start().queryParameter("state")
        shouldThrow<IOException> { session.finish(mapOf("state" to "wrong", "code" to "y")) }
        shouldThrow<IOException> {
            session.finish(mapOf("state" to state, "code" to "y", "iss" to "https://evil.example"))
        }
        // An answer counts once
        shouldThrow<IOException> { session.finish(mapOf("state" to state, "code" to "y")) }
        requests shouldHaveSize 0
        tokensPreference.get() shouldBe ""
    }

    @Test
    fun `says why the service refused`() = runTest {
        val session = session()
        val state = session.start().queryParameter("state")
        shouldThrow<IOException> {
            session.finish(mapOf("state" to state, "error" to "access_denied", "error_description" to "You said no"))
        }.message shouldContain "You said no"
    }

    @Test
    fun `renews an expired token once and keeps the newest refresh token`() = runTest {
        val session = session().also { it.login() }
        requests.clear()
        now += 5.hours
        respond = { if (it.url.encodedPath == "/token") 200 to tokens("access-2", "refresh-2") else 200 to "" }

        session.request().close()
        session.request().close()

        requests.map { it.url.encodedPath } shouldBe listOf("/token", "/api", "/api")
        requests[0].form()["refresh_token"] shouldBe "refresh-1"
        requests[2].header("Authorization") shouldBe "Bearer access-2"
        tokensPreference.get() shouldContain "refresh-2"
    }

    @Test
    fun `keeps the refresh token when no new one is sent`() = runTest {
        val session = session().also { it.login() }
        now += 5.hours
        respond = { if (it.url.encodedPath == "/token") 200 to tokens("access-2", null) else 200 to "" }
        session.request().close()
        tokensPreference.get() shouldContain "refresh-1"
    }

    @Test
    fun `renews a token the service rejects`() = runTest {
        val session = session().also { it.login() }
        respond = {
            when {
                it.url.encodedPath == "/token" -> 200 to tokens("access-2", "refresh-2")
                it.header("Authorization") == "Bearer access-2" -> 200 to ""
                else -> 401 to ""
            }
        }
        session.request().use { it.code shouldBe 200 }
    }

    @Test
    fun `ends the login only when the service says so`() = runTest {
        val session = session().also { it.login() }
        now += 5.hours
        respond = { 503 to "" }
        shouldThrow<IOException> { session.request() }
        tokensPreference.get() shouldNotBe ""

        respond = { 400 to """{"error":"invalid_grant"}""" }
        shouldThrow<IOException> { session.request() }
        tokensPreference.get() shouldBe ""
        expirations shouldBe 1
    }
}
