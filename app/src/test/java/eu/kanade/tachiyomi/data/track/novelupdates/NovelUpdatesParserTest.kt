package eu.kanade.tachiyomi.data.track.novelupdates

import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import org.jsoup.Jsoup
import org.junit.jupiter.api.Test

class NovelUpdatesParserTest {

    private fun page(body: String, head: String = "") =
        Jsoup.parse("<html><head>$head</head><body>$body</body></html>", "https://www.novelupdates.com/")

    @Test
    fun `reads the id and list of a series`() {
        val series = NovelUpdatesParser.parseSeries(
            page(
                head = """<link rel="shortlink" href="https://www.novelupdates.com/?p=5844">""",
                body = """<div class="sticon"><span class="sttitle"><a href="/reading-list/?list=2">Plan to Read</a>""",
            ),
        )
        series shouldBe NovelUpdatesSeries(id = 5844, listId = 2, listName = "Plan to Read")
    }

    @Test
    fun `a series that can still be added is on no list`() {
        val series = NovelUpdatesParser.parseSeries(
            page("""<input id="mypostid" value="12"><div class="sticon"><img src="/img/addme.png"></div>"""),
        )
        series shouldBe NovelUpdatesSeries(id = 12, listId = null, listName = null)
    }

    @Test
    fun `a page without an id is not a series`() {
        NovelUpdatesParser.parseSeries(page("<p>Just a moment...</p>")) shouldBe null
    }

    @Test
    fun `reads search results`() {
        val results = NovelUpdatesParser.parseSearch(
            page(
                """
                <div class="search_main_box_nu">
                  <div class="search_img_nu"><img src="/covers/a.jpg"></div>
                  <div class="search_body_nu">
                    <div class="search_title"><span id="sid77"></span>
                      <a href="https://www.novelupdates.com/series/a-novel/">A Novel</a></div>
                    <div class="search_genre">Action</div>
                    Starts here... more>><span class="testhide"> and goes on.<<less</span>
                  </div>
                </div>
                """,
            ),
        )
        results shouldHaveSize 1
        results.single() shouldBe NovelUpdatesSearchResult(
            id = 77,
            title = "A Novel",
            url = "https://www.novelupdates.com/series/a-novel/",
            coverUrl = "https://www.novelupdates.com/covers/a.jpg",
            summary = "Starts here and goes on.",
        )
    }

    @Test
    fun `reads notes with the 0 WordPress adds`() {
        val answer = """{"notes":"He said \"hi\"<br/>total chapters read: 41","tags":"fun"}0"""
        val notes = NovelUpdatesParser.parseNotes(answer, Json)
        notes shouldBe NovelUpdatesNotes("He said \"hi\"<br/>total chapters read: 41", "fun")
        NovelUpdatesParser.progressIn(notes!!.notes) shouldBe 41
    }

    @Test
    fun `an answer that is not notes is never taken for empty ones`() {
        listOf("0", "", "<html>login</html>", """{"error":1}""", "{broken}").forEach {
            NovelUpdatesParser.parseNotes(it, Json) shouldBe null
        }
    }

    @Test
    fun `progress keeps the rest of the notes`() {
        NovelUpdatesParser.withProgress("", 3) shouldBe "total chapters read: 3"
        NovelUpdatesParser.withProgress("Great", 3) shouldBe "Great<br/>total chapters read: 3"
        NovelUpdatesParser.withProgress("A<br/>Total Chapters Read: 3<br/>B", 14) shouldBe
            "A<br/>total chapters read: 14<br/>B"
    }

    @Test
    fun `lists are matched by name before their number`() {
        val lists = mapOf(0L to "Reading List", 1L to "Favourites", 2L to "Completed", 6L to "Plan to Read")
        NovelUpdatesParser.listFor(NovelUpdates.COMPLETED, lists) shouldBe 2L
        NovelUpdatesParser.listFor(NovelUpdates.PLAN_TO_READ, lists) shouldBe 6L
        NovelUpdatesParser.listFor(NovelUpdates.DROPPED, lists) shouldBe null
        NovelUpdatesParser.listFor(NovelUpdates.DROPPED, emptyMap()) shouldBe 4L
        NovelUpdatesParser.statusOf(1L, "Favourites") shouldBe NovelUpdates.READING
        NovelUpdatesParser.statusOf(1L, null) shouldBe NovelUpdates.COMPLETED
    }
}
