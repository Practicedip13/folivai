package eu.kanade.tachiyomi.data.track.novellist

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.Cookie
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.ByteString.Companion.encodeUtf8
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.InMemoryPreferenceStore
import java.io.IOException
import kotlin.time.Clock
import kotlin.time.Instant

class NovelListTest {

    private class Sent(val line: String, val headers: Headers, val body: String)

    private var now = Instant.fromEpochSeconds(1_800_000_000)
    private val sent = mutableListOf<Sent>()
    private val responses = ArrayDeque<Pair<Int, String>>()
    private var expirations = 0

    private val client = OkHttpClient.Builder()
        .build()
    private val answering = client.newBuilder()
        .addInterceptor { chain ->
            val request = chain.request()
            val body = request.body?.let { body -> Buffer().also(body::writeTo).readUtf8() }.orEmpty()
            sent += Sent("${request.method} ${request.url.encodedPath}", request.headers, body)
            val (code, answer) = responses.removeFirst()
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("")
                .body(answer.toResponseBody())
                .build()
        }
        .build()

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }
    private val tokensPreference = InMemoryPreferenceStore.InMemoryPreference("tokens", null, "")
    private val session = NovelListSession(
        client = answering,
        json = json,
        tokensPreference = tokensPreference,
        onExpired = { expirations++ },
        clock = object : Clock {
            override fun now() = this@NovelListTest.now
        },
    )
    private val api = NovelListApi(answering, { it.proceed(it.request()) }, json)

    private val token = """{"access_token":"a1","refresh_token":"r1","expires_at":1800003600,"user":{"id":"é"}}"""

    private fun cookie(name: String, value: String) =
        Cookie.Builder().name(name).value(value).domain("www.novellist.co").build()

    /** Asks for something with the session, and returns the token that was sent. */
    private fun useSession(): String? {
        val withSession = OkHttpClient.Builder()
            .addInterceptor(session.interceptor)
            .apply { answering.interceptors.forEach { addInterceptor(it) } }
            .build()
        val request = Request.Builder().url("https://example.org/me").build()
        withSession.newCall(request).execute().close()
        return sent.last().headers["Authorization"]
    }

    @Test
    fun `takes over a login that is split over cookies`() {
        val value = "base64-" + token.encodeUtf8().base64Url().trimEnd('=')
        val cookies = value.chunked(12).mapIndexed { index, part -> cookie("novellist.$index", part) }
        session.takeOver(cookies.reversed()) shouldBe true

        responses += 200 to ""
        useSession() shouldBe "Bearer a1"
    }

    @Test
    fun `takes over a login in one cookie`() {
        session.takeOver(listOf(cookie("novellist", "base64-" + token.encodeUtf8().base64()))) shouldBe true
    }

    @Test
    fun `no login is taken from other cookies`() {
        session.takeOver(emptyList()) shouldBe false
        session.takeOver(listOf(cookie("novellist", "base64-broken"))) shouldBe false
        NovelListSession.isSessionCookie(cookie("novellist-code-verifier", "x")) shouldBe false
        tokensPreference.get() shouldBe ""
    }

    @Test
    fun `renews a login before it ends and keeps the new one`() {
        tokensPreference.set(token)
        now = Instant.fromEpochSeconds(1_800_003_500)
        responses += 200 to """{"access_token":"a2","refresh_token":"r2","expires_at":1800007200}"""
        responses += 200 to ""
        useSession() shouldBe "Bearer a2"
        sent.first().body shouldBe """{"refresh_token":"r1"}"""
        tokensPreference.get() shouldContain "r2"
    }

    @Test
    fun `a login that can't be renewed ends`() {
        tokensPreference.set(token)
        responses += 401 to ""
        responses += 400 to ""
        shouldThrow<IOException> { useSession() }.message shouldContain "log in again"
        expirations shouldBe 1
        tokensPreference.get() shouldBe ""
    }

    @Test
    fun `a login survives its service being down`() {
        tokensPreference.set(token)
        now = Instant.fromEpochSeconds(1_800_009_000)
        responses += 503 to ""
        shouldThrow<IOException> { useSession() }
        expirations shouldBe 0
        tokensPreference.get() shouldBe token
    }

    @Test
    fun `finds novels`() = runTest {
        responses += 200 to """[{"id":"0194a231-8c83-7b92-8b0a-6935cea6a31d","slug":"shadow-slave",
            "english_title":"Shadow Slave","raw_title":"","status":"ONGOING","chapter_count":null,"labels":[]}]"""
        val novels = api.search("Shadow \"Slave\"")
        sent.single().body shouldBe """{"title_search_query":"Shadow \"Slave\""}"""
        novels shouldHaveSize 1
        novels.single().englishTitle shouldBe "Shadow Slave"

        responses += 200 to "null"
        api.search("nothing") shouldHaveSize 0
    }

    @Test
    fun `a novel that isn't on the list has no entry`() = runTest {
        responses += 404 to ""
        api.findEntry("id") shouldBe null
        responses += 200 to """{"status":"UNKNOWN","chapter_count":0}"""
        api.findEntry("id") shouldBe null
        responses += 200 to """{"status":"IN_PROGRESS","chapter_count":41,"note":"Great","novel":{}}"""
        api.findEntry("id") shouldBe NovelListEntry("IN_PROGRESS", 41, note = "Great")
    }

    @Test
    fun `an entry without a rating is saved without one`() = runTest {
        responses += 204 to ""
        api.saveEntry("id", NovelListEntry("PLANNED", 0, note = "Great"))
        sent.single().line shouldBe "PUT /api/users/current/reading-list/id"
        sent.single().body shouldBe """{"status":"PLANNED","chapter_count":0,"note":"Great"}"""
    }
}
