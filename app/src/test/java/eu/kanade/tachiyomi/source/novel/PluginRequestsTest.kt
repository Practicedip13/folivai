package eu.kanade.tachiyomi.source.novel

import eu.kanade.tachiyomi.FakeServer
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test

class PluginRequestsTest {

    private val server = FakeServer()
    private val requests = PluginRequests(server.client)

    @AfterEach
    fun tearDown() = server.close()

    private fun nextAnswer(): JsonObject = Json.decodeFromString(requests.await(5_000))

    @Test
    fun `asks for what the plugin wants and hands over the answer`() {
        server.answer("<p>Chapitre \u00e9crit</p>")

        val id = requests.start(
            """
            {"url":"https://example.com/novel?page=1","method":"POST","followRedirects":true,
             "headers":[["X-Mine","yes"],["Host","elsewhere.com"]],"text":"a=1","type":"text/plain"}
            """,
        )

        val answer = nextAnswer()
        answer["id"]?.content shouldBe id
        answer["status"]?.content shouldBe "200"
        requests.text(id, "") shouldBe "<p>Chapitre \u00e9crit</p>"
        val request = server.requests.single()
        request.path shouldBe "/novel?page=1"
        request.body shouldBe "a=1"
        request.header("X-Mine") shouldBe "yes"
        request.header("Host") shouldContain "127.0.0.1"
    }

    @Test
    fun `what goes wrong reaches the plugin as an answer`() {
        val offline = requests.start(
            """{"url":"https://example.com/","method":"GET","followRedirects":true,"headers":[]}""",
        )
        nextAnswer().let {
            it["id"]?.content shouldBe offline
            it["error"]?.content shouldBe "offline"
        }

        val _ = requests.start("""{"url":"nowhere","method":"GET","followRedirects":true,"headers":[]}""")
        nextAnswer()["error"]?.content shouldBe "Not a web address: nowhere"
    }

    @Test
    fun `waiting ends when the plugin is cancelled or has waited enough`() {
        requests.await(10) shouldBe ""
        requests.cancel()
        requests.await(-1) shouldContain "cancelled"
    }
}
