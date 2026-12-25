package eu.kanade.tachiyomi.source.novel

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import logcat.LogPriority
import mihon.core.metro.AppCoroutineScope
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.logcat
import tachiyomi.i18n.MR
import java.io.File
import java.io.IOException

/** Finds, installs and updates the plugins of LNReader. */
@Inject
@SingleIn(AppScope::class)
class NovelPluginManager(
    private val context: Context,
    private val preferences: SourcePreferences,
    private val networkHelper: NetworkHelper,
    private val runtimes: PluginRuntimes,
    @AppCoroutineScope private val scope: CoroutineScope,
) {

    private val directory = File(context.filesDir, "novel-plugins")
    private val index = File(directory, "installed.json")
    private val mutex = Mutex()

    /** Null until they are read from the disk. */
    private val installedPlugins = MutableStateFlow<List<NovelPlugin>?>(null)

    val installed: Flow<List<NovelPlugin>> = installedPlugins.filterNotNull()

    val sources: Flow<List<NovelPluginSource>> = installed.map { plugins -> plugins.map(::createSource) }

    val repositories: Flow<Set<String>> = preferences.novelPluginRepositories.changes()

    val available: StateFlow<List<NovelPluginListing>>
        field = MutableStateFlow(emptyList<NovelPluginListing>())

    /** The newer version of plugins that have one. */
    val updates: Flow<List<NovelPluginListing>> = combine(installed, available) { plugins, listings ->
        val current = plugins.associateBy { it.listing.id }
        listings.filter { listing -> current[listing.id]?.let { listing.isNewerThan(it.listing) } == true }
    }

    fun getIconUrl(sourceId: Long): String? =
        installedPlugins.value?.find { it.sourceId == sourceId }?.listing?.iconUrl?.ifEmpty { null }

    init {
        scope.launch(Dispatchers.IO) { installedPlugins.value = readIndex() }
    }

    private fun readIndex(): List<NovelPlugin> = try {
        if (index.exists()) json.decodeFromString<List<NovelPlugin>>(index.readText()) else emptyList()
    } catch (e: SerializationException) {
        logcat(LogPriority.ERROR, e)
        emptyList()
    }

    private fun createSource(plugin: NovelPlugin): NovelPluginSource {
        val getCode = { codeOf(plugin.sourceId).readText() }
        if (plugin.details.settings.isEmpty()) return NovelPluginSource(plugin, runtimes, getCode)
        return ConfigurableNovelPluginSource(plugin, runtimes, getCode) {
            scope.launch { runtimes.forget(plugin.sourceId) }
        }
    }

    private fun codeOf(sourceId: Long) = File(directory, "$sourceId.js")

    /** @return the repositories that couldn't be read. */
    suspend fun refresh(): Set<String> = coroutineScope {
        val listings = preferences.novelPluginRepositories.get().map { url ->
            async {
                url to try {
                    fetchRepository(url)
                } catch (e: IOException) {
                    logcat(LogPriority.WARN, e) { "Failed to read $url" }
                    null
                }
            }
        }.awaitAll()
        available.value = listings.flatMap { (_, plugins) -> plugins.orEmpty() }
            .groupBy { it.id }
            .map { (_, sameId) -> sameId.reduce { newest, next -> if (next.isNewerThan(newest)) next else newest } }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
        listings.filter { (_, plugins) -> plugins == null }.map { (url, _) -> url }.toSet()
    }

    @Throws(IOException::class)
    private suspend fun fetchRepository(url: String): List<NovelPluginListing> = withContext(Dispatchers.IO) {
        val text = networkHelper.client.newCall(GET(url)).awaitSuccess().use { it.body.string() }
        try {
            json.decodeFromString<List<NovelPluginListing>>(text)
        } catch (e: SerializationException) {
            throw IOException(context.stringResource(MR.strings.novel_repository_invalid), e)
        }
    }

    @Throws(IOException::class)
    suspend fun addRepository(url: String) {
        if (!url.startsWith("https://") && !url.startsWith("http://")) {
            throw IOException(context.stringResource(MR.strings.novel_repository_invalid))
        }
        val plugins = fetchRepository(url)
        if (plugins.isEmpty()) throw IOException(context.stringResource(MR.strings.novel_repository_invalid))
        preferences.novelPluginRepositories.set(preferences.novelPluginRepositories.get() + url)
        val _ = refresh()
    }

    suspend fun removeRepository(url: String) {
        preferences.novelPluginRepositories.set(preferences.novelPluginRepositories.get() - url)
        val _ = refresh()
    }

    /** Installs [listing], over the version that is there. */
    suspend fun install(listing: NovelPluginListing) = withContext(Dispatchers.IO) {
        val code = networkHelper.client.newCall(GET(listing.url)).awaitSuccess().use { it.body.string() }
        val details = runtimes.create(listing.id, listing.sourceId) { code }.use { runtime ->
            json.decodeFromJsonElement(NovelPlugin.Details.serializer(), runtime.describe())
        }
        change { plugins ->
            directory.mkdirs()
            codeOf(listing.sourceId).writeText(code)
            plugins.filterNot { it.sourceId == listing.sourceId } + NovelPlugin(listing, details)
        }
        runtimes.forget(listing.sourceId)
    }

    suspend fun uninstall(plugin: NovelPlugin) = withContext(Dispatchers.IO) {
        change { plugins -> plugins.filterNot { it.sourceId == plugin.sourceId } }
        runtimes.forget(plugin.sourceId)
        codeOf(plugin.sourceId).delete()
        context.deleteSharedPreferences(AndroidNovelPluginHost.storageName(plugin.sourceId))
        context.deleteSharedPreferences("source_${plugin.sourceId}")
    }

    private suspend fun change(update: (List<NovelPlugin>) -> List<NovelPlugin>) = mutex.withLock {
        val plugins = update(installed.first()).sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.listing.name })
        // Moved into place, so a crash can't leave half of it
        val temporary = File(directory, "installed.tmp")
        temporary.writeText(json.encodeToString(plugins))
        if (!temporary.renameTo(index)) throw IOException("Couldn't save the installed plugins")
        installedPlugins.value = plugins
    }

    companion object {
        /** The plugins that come with LNReader. */
        const val LNREADER_REPOSITORY =
            "https://raw.githubusercontent.com/LNReader/lnreader-plugins/plugins/v3.0.0/.dist/plugins.min.json"

        fun isRepository(url: String): Boolean = url.substringBefore('?').endsWith("/plugins.min.json")

        private val json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
        }
    }
}
