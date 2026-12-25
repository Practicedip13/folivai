package eu.kanade.tachiyomi.source.novel

import eu.kanade.tachiyomi.source.model.Filter
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test

class NovelPluginFiltersTest {

    private val fields = Json.decodeFromString<List<NovelPlugin.Field>>(
        """
        [
          {"key":"order","label":"Order","type":"Picker","value":"new",
           "options":[{"label":"Top","value":"top"},{"label":"New","value":"new"}]},
          {"key":"author","label":"Author","type":"Text","value":""},
          {"key":"full","label":"Finished","type":"Switch","value":true},
          {"key":"tags","label":"Tags","type":"Checkbox","value":["b"],
           "options":[{"label":"A","value":"a"},{"label":"B","value":"b"}]},
          {"key":"genres","label":"Genres","type":"XCheckbox","value":{"include":["a"],"exclude":["b"]},
           "options":[{"label":"A","value":"a"},{"label":"B","value":"b"},{"label":"C","value":"c"}]},
          {"key":"odd","label":"Odd","type":"Unheard of"}
        ]
        """,
    )

    @Test
    fun `untouched filters give the plugin its own defaults`() {
        fields.toFilterList().toPluginFilters() shouldBe Json.parseToJsonElement(
            """
            {
              "order":{"type":"Picker","value":"new"},
              "author":{"type":"Text","value":""},
              "full":{"type":"Switch","value":true},
              "tags":{"type":"Checkbox","value":["b"]},
              "genres":{"type":"XCheckbox","value":{"include":["a"],"exclude":["b"]}}
            }
            """,
        )
    }

    @Test
    fun `what the reader picks reaches the plugin`() {
        val filters = fields.toFilterList()
        (filters[0] as Filter.Select<*>).state = 0
        (filters[1] as Filter.Text).state = "Austen"
        (filters[2] as Filter.CheckBox).state = false

        val chosen = filters.toPluginFilters()
        chosen["order"] shouldBe Json.parseToJsonElement("""{"type":"Picker","value":"top"}""")
        chosen["author"] shouldBe Json.parseToJsonElement("""{"type":"Text","value":"Austen"}""")
        chosen["full"] shouldBe Json.parseToJsonElement("""{"type":"Switch","value":false}""")
    }
}
