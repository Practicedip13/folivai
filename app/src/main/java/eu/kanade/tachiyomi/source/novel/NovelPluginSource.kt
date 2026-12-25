package eu.kanade.tachiyomi.source.novel

import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.MultiSelectListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceScreen
import androidx.preference.SwitchPreferenceCompat
import eu.kanade.tachiyomi.source.ConfigurableSource
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Headers

/** Asks a novel plugin for what the app shows. */
open class NovelPluginSource(
    val plugin: NovelPlugin,
    private val runtimes: PluginRuntimes,
    private val getCode: () -> String,
) : TextSource() {

    override val id: Long = plugin.sourceId

    override val name: String = plugin.listing.name

    // HttpSource has no other way to state it yet
    @Suppress("OVERRIDE_DEPRECATION")
    override val lang: String = plugin.listing.language

    override val baseUrl: String = plugin.listing.site.trimEnd('/')

    override val supportsLatest: Boolean = true

    override fun headersBuilder(): Headers.Builder = super.headersBuilder().apply {
        plugin.details.imageHeaders.forEach { (name, value) -> if (value != null) set(name, value) }
        if (get("Referer") == null) add("Referer", "$baseUrl/")
    }

    override fun getFilterList(): FilterList = plugin.details.filters.toFilterList()

    /** What the last page had, since plugins don't tell which one is the last and some sites repeat it forever. */
    @Volatile
    private var lastPage: List<String> = emptyList()

    override suspend fun getPopularManga(page: Int): MangasPage = getNovels(page, latest = false, FilterList())

    override suspend fun getLatestUpdates(page: Int): MangasPage = getNovels(page, latest = true, FilterList())

    override suspend fun getSearchManga(page: Int, query: String, filters: FilterList): MangasPage {
        if (query.isBlank()) return getNovels(page, latest = false, filters)
        return listNovels(page, "search") { put("query", query.trim()) }
    }

    private suspend fun getNovels(page: Int, latest: Boolean, filters: FilterList) = listNovels(page, "popular") {
        put("latest", latest)
        put("filters", filters.toPluginFilters())
    }

    private suspend fun listNovels(page: Int, method: String, build: JsonObjectBuilder.() -> Unit): MangasPage {
        val novels = call(ListSerializer(ListedNovel.serializer()), method) {
            put("page", page)
            build()
        }
        val paths = novels.map { it.path }
        val isRepeated = page > 1 && paths == lastPage
        lastPage = paths
        val entries = novels.map { novel ->
            SManga.create().apply {
                url = novel.path
                title = novel.name
                thumbnail_url = coverOf(novel.cover)
            }
        }
        return MangasPage(entries, hasNextPage = novels.isNotEmpty() && !isRepeated)
    }

    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate {
        val novel = call(Novel.serializer(), "novel") {
            put("path", manga.url)
            put("withChapters", fetchChapters)
        }
        // Plugins list them in the order they are read
        val updatedChapters = if (fetchChapters) novel.chapters.map { it.toSChapter() }.asReversed() else chapters
        return SMangaUpdate(manga.fillFrom(novel), updatedChapters)
    }

    private fun SManga.fillFrom(novel: Novel): SManga = apply {
        if (!novel.name.isNullOrBlank() && novel.name != UNTITLED) title = novel.name
        author = novel.author
        artist = novel.artist
        description = novel.summary?.trim()
        genres = novel.genres.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }
        status = STATUSES[novel.status] ?: SManga.UNKNOWN
        coverOf(novel.cover)?.let { thumbnail_url = it }
        memo = memoOf(novel.url)
    }

    private fun Chapter.toSChapter(): SChapter = SChapter.create().also {
        it.url = path
        it.name = name
        it.number = number?.toBigDecimal()?.stripTrailingZeros()?.toPlainString() ?: UNKNOWN_NUMBER
        it.date_upload = time
        it.scanlators = listOfNotNull(scanlator)
        it.memo = memoOf(url)
    }

    private fun coverOf(url: String?): String? = when {
        url == null -> null
        url.startsWith("//") -> "https:$url"
        url.startsWith("http") -> url
        else -> null
    }

    override suspend fun getChapterHtml(chapter: SChapter): String =
        call(JsonPrimitive.serializer(), "chapter") { put("path", chapter.url) }.content

    override suspend fun getPageList(chapter: SChapter): List<Page> = throw UnsupportedOperationException("Unused")

    /** Asking the plugin takes too long for where these are needed, so it is kept with the entry. */
    private fun memoOf(url: String) = buildJsonObject { put(MEMO_URL, url) }

    private fun urlOf(memo: JsonObject, path: String): String =
        memo[MEMO_URL]?.content ?: if (path.startsWith("http")) path else "$baseUrl/${path.trimStart('/')}"

    override fun getMangaUrl(manga: SManga): String = urlOf(manga.memo, manga.url)

    override fun getChapterUrl(chapter: SChapter): String = urlOf(chapter.memo, chapter.url)

    private suspend fun <T> call(
        deserializer: DeserializationStrategy<T>,
        method: String,
        arguments: JsonObjectBuilder.() -> Unit,
    ): T {
        val answer = runtimes.call(plugin.listing.id, id, getCode, method, buildJsonObject(arguments))
        return json.decodeFromJsonElement(deserializer, answer)
    }

    @Serializable
    private class ListedNovel(val name: String, val path: String, val cover: String? = null)

    @Serializable
    private class Novel(
        val name: String? = null,
        val cover: String? = null,
        val genres: String? = null,
        val summary: String? = null,
        val author: String? = null,
        val artist: String? = null,
        val status: String? = null,
        val url: String,
        val chapters: List<Chapter>,
    )

    @Serializable
    private class Chapter(
        val name: String,
        val path: String,
        val number: Double? = null,
        val time: Long = 0,
        val scanlator: String? = null,
        val url: String,
    )

    private companion object {
        val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

        const val MEMO_URL = "url"

        /** The app looks for one in the name of the chapter then. */
        const val UNKNOWN_NUMBER = "nan"

        /** What plugins answer when they didn't find the name. */
        const val UNTITLED = "Untitled"

        val STATUSES = mapOf(
            "Ongoing" to SManga.ONGOING,
            "Completed" to SManga.COMPLETED,
            "Licensed" to SManga.LICENSED,
            "Publishing Finished" to SManga.PUBLISHING_FINISHED,
            "Cancelled" to SManga.CANCELLED,
            "On Hiatus" to SManga.ON_HIATUS,
            "Inactive" to SManga.ON_HIATUS,
        )
    }
}

/** A plugin that has something to set. */
class ConfigurableNovelPluginSource(
    plugin: NovelPlugin,
    runtimes: PluginRuntimes,
    getCode: () -> String,
    private val onSettingsChange: () -> Unit,
) : NovelPluginSource(plugin, runtimes, getCode), ConfigurableSource {

    override fun setupPreferenceScreen(screen: PreferenceScreen) {
        plugin.details.settings.forEach { setting ->
            val preference = createPreference(screen, setting)
            preference.key = setting.key
            preference.title = setting.label.ifEmpty { setting.key }
            preference.setOnPreferenceChangeListener { _, _ ->
                onSettingsChange()
                true
            }
            screen.addPreference(preference)
        }
    }

    private fun createPreference(screen: PreferenceScreen, setting: NovelPlugin.Field): Preference {
        val context = screen.context
        val labels = setting.options.map { it.label }.toTypedArray<CharSequence>()
        val values = setting.options.map { it.value?.content.orEmpty() }.toTypedArray<CharSequence>()
        val default = setting.value
        return when (setting.type) {
            NovelPlugin.SWITCH -> SwitchPreferenceCompat(context).apply {
                setDefaultValue((default as? JsonPrimitive)?.booleanOrNull == true)
            }
            NovelPlugin.SELECT -> ListPreference(context).apply {
                entries = labels
                entryValues = values
                setDefaultValue(default?.content)
                summaryProvider = ListPreference.SimpleSummaryProvider.getInstance()
            }
            NovelPlugin.CHECKBOX_GROUP -> MultiSelectListPreference(context).apply {
                entries = labels
                entryValues = values
                setDefaultValue((default as? JsonArray)?.mapNotNull { it.content }?.toSet().orEmpty())
            }
            else -> EditTextPreference(context).apply {
                setDefaultValue(default?.content.orEmpty())
                summaryProvider = EditTextPreference.SimpleSummaryProvider.getInstance()
            }
        }
    }
}
