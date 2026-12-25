package eu.kanade.tachiyomi.source.novel

import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A filter as the app shows it, that knows what the plugin wants to hear about it. */
private interface PluginFilter {
    val field: NovelPlugin.Field

    fun toValue(): JsonElement
}

private class PickerFilter(override val field: NovelPlugin.Field) :
    Filter.Select<String>(
        name = field.label,
        values = field.options.map { it.label }.toTypedArray(),
        state = field.options.indexOfFirst { it.value?.content == field.value?.content }.coerceAtLeast(0),
    ),
    PluginFilter {
    override fun toValue() = field.options.getOrNull(state)?.value ?: JsonPrimitive("")
}

private class TextFilter(override val field: NovelPlugin.Field) :
    Filter.Text(field.label, field.value?.content.orEmpty()),
    PluginFilter {
    override fun toValue() = JsonPrimitive(state)
}

private class ListFilter(override val field: NovelPlugin.Field) :
    Filter.Text(field.label, field.value.contents().joinToString()),
    PluginFilter {
    override fun toValue() = state.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toJson()
}

private class SwitchFilter(override val field: NovelPlugin.Field) :
    Filter.CheckBox(field.label, (field.value as? JsonPrimitive)?.booleanOrNull == true),
    PluginFilter {
    override fun toValue() = JsonPrimitive(state)
}

private class CheckedOption(val value: String, label: String, state: Boolean) : Filter.CheckBox(label, state)

private class CheckboxesFilter(override val field: NovelPlugin.Field) :
    Filter.Group<CheckedOption>(
        name = field.label,
        state = field.options.map { option ->
            val value = option.value?.content.orEmpty()
            CheckedOption(value, option.label, value in field.value.contents())
        },
    ),
    PluginFilter {
    override fun toValue() = state.filter { it.state }.map { it.value }.toJson()
}

private class ExcludableOption(val value: String, label: String, state: Int) : Filter.TriState(label, state)

private class ExcludableCheckboxesFilter(override val field: NovelPlugin.Field) :
    Filter.Group<ExcludableOption>(
        name = field.label,
        state = field.options.map { option ->
            val value = option.value?.content.orEmpty()
            val default = field.value as? JsonObject
            val optionState = when (value) {
                in default?.get("include").contents() -> TriState.STATE_INCLUDE
                in default?.get("exclude").contents() -> TriState.STATE_EXCLUDE
                else -> TriState.STATE_IGNORE
            }
            ExcludableOption(value, option.label, optionState)
        },
    ),
    PluginFilter {
    override fun toValue() = buildJsonObject {
        put("include", state.filter { it.isIncluded() }.map { it.value }.toJson())
        put("exclude", state.filter { it.isExcluded() }.map { it.value }.toJson())
    }
}

internal fun List<NovelPlugin.Field>.toFilterList() = FilterList(
    mapNotNull { field ->
        when (field.type) {
            NovelPlugin.PICKER -> PickerFilter(field)
            NovelPlugin.TEXT -> TextFilter(field)
            NovelPlugin.MULTI_TEXT -> ListFilter(field)
            NovelPlugin.SWITCH -> SwitchFilter(field)
            NovelPlugin.CHECKBOXES -> CheckboxesFilter(field)
            NovelPlugin.EXCLUDABLE_CHECKBOXES -> ExcludableCheckboxesFilter(field)
            else -> null
        }
    },
)

/** The form in which plugins get the filters that were chosen. */
internal fun FilterList.toPluginFilters(): JsonObject = buildJsonObject {
    filterIsInstance<PluginFilter>().forEach { filter ->
        val chosen = buildJsonObject {
            put("type", filter.field.type)
            put("value", filter.toValue())
        }
        put(filter.field.key, chosen)
    }
}

private fun JsonElement?.contents(): List<String> = (this as? JsonArray)?.mapNotNull { it.content }.orEmpty()

private fun List<String>.toJson() = JsonArray(map(::JsonPrimitive))
