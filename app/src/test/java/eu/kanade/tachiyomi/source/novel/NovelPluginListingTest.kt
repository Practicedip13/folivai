package eu.kanade.tachiyomi.source.novel

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.domain.source.model.NovelSourceIds

class NovelPluginListingTest {

    private fun listing(version: String = "1.0.0", id: String = "novel", lang: String = "English") =
        NovelPluginListing(id, "Novel", "https://example.com/", lang, version, "https://example.com/novel.js")

    @Test
    fun `versions are compared by number`() {
        listing("1.10.0").isNewerThan(listing("1.9.3")) shouldBe true
        listing("1.9.3").isNewerThan(listing("1.10.0")) shouldBe false
        listing("2.0").isNewerThan(listing("2.0.0")) shouldBe false
        listing("2.0.1").isNewerThan(listing("2.0")) shouldBe true
    }

    @Test
    fun `languages are found with and without marks for the direction`() {
        listing(lang = "English").language shouldBe "en"
        listing(lang = "\u200Eالعربية").language shouldBe "ar"
        listing(lang = "中文, 汉语, 漢語").language shouldBe "zh"
        listing(lang = "Klingon").language shouldBe "other"
    }

    @Test
    fun `ids of novel sources are stable, positive and recognised`() {
        val id = listing(id = "royalroad").sourceId
        id shouldBe listing(id = "royalroad", version = "9").sourceId
        (id > 0) shouldBe true
        (id in NovelSourceIds) shouldBe true
        (listing(id = "scribblehub").sourceId == id) shouldBe false
        (0L in NovelSourceIds) shouldBe false
        (Long.MAX_VALUE in NovelSourceIds) shouldBe false
        (-id in NovelSourceIds) shouldBe false
    }

    @Test
    fun `repositories are told from extension stores by their file`() {
        NovelPluginManager.isRepository(NovelPluginManager.LNREADER_REPOSITORY) shouldBe true
        NovelPluginManager.isRepository("https://example.com/plugins.min.json?raw=true") shouldBe true
        NovelPluginManager.isRepository("https://example.com/index.min.json") shouldBe false
    }
}
