package eu.kanade.tachiyomi.source.novel

import android.content.Context
import app.cash.quickjs.QuickJs
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import mihon.core.metro.AppCoroutineScope
import okhttp3.OkHttpClient
import java.io.Closeable
import java.util.concurrent.Executors
import kotlin.time.Duration.Companion.minutes

/** The engines that plugins run in. Only the last used ones stay loaded, since each takes some megabytes. */
@Inject
@SingleIn(AppScope::class)
class PluginRuntimes(
    private val context: Context,
    private val networkHelper: NetworkHelper,
    @AppCoroutineScope private val scope: CoroutineScope,
) {

    private class Entry(val runtime: PluginRuntime) {
        var users = 0
        var uses = 0
    }

    private val mutex = Mutex()

    /** Those used last are at the end. */
    private val entries = LinkedHashMap<Long, Entry>(16, 0.75f, true)

    private val library by lazy {
        val script = context.assets.open("novel-plugins/runtime.js").use { it.readBytes().decodeToString() }
        QuickJs.create().use { it.compile(script, "runtime.js") }
    }

    fun create(pluginId: String, sourceId: Long, getCode: () -> String): PluginRuntime {
        val host = AndroidNovelPluginHost(
            pluginId = pluginId,
            storage = context.getSharedPreferences(
                AndroidNovelPluginHost.storageName(sourceId),
                Context.MODE_PRIVATE,
            ),
            settings = AndroidNovelPluginHost.settingsOf(sourceId),
        )
        return PluginRuntime({ library }, getCode, host, networkHelper.client)
    }

    suspend fun call(
        pluginId: String,
        sourceId: Long,
        getCode: () -> String,
        method: String,
        arguments: JsonObject,
    ): JsonElement {
        val entry = mutex.withLock {
            entries.getOrPut(sourceId) { Entry(create(pluginId, sourceId, getCode)) }.also {
                it.users++
                it.uses++
            }
        }
        try {
            return entry.runtime.call(method, arguments)
        } finally {
            withContext(NonCancellable) { release(sourceId, entry) }
        }
    }

    private suspend fun release(sourceId: Long, entry: Entry) = mutex.withLock {
        entry.users--
        if (entries.values.none { it === entry }) {
            if (entry.users == 0) entry.runtime.close()
            return@withLock
        }
        val idle = entries.filterValues { it.users == 0 }.keys
        idle.take((entries.size - MAX_LOADED).coerceAtLeast(0)).forEach { entries.remove(it)?.runtime?.close() }

        val usesNow = entry.uses
        scope.launch {
            delay(1.minutes)
            mutex.withLock {
                if (entry.uses == usesNow && entries.remove(sourceId, entry)) entry.runtime.close()
            }
        }
    }

    /** For when the plugin or its settings changed, which it only reads when it is loaded. */
    suspend fun forget(sourceId: Long) = mutex.withLock {
        val entry = entries.remove(sourceId)
        if (entry?.users == 0) entry.runtime.close()
    }

    private companion object {
        const val MAX_LOADED = 4
    }
}

/** One plugin in an engine of its own, which only ever runs on one thread. */
class PluginRuntime(
    private val getLibrary: () -> ByteArray,
    private val getCode: () -> String,
    private val host: AndroidNovelPluginHost,
    private val client: OkHttpClient,
) : Closeable {

    // Parsing deeply nested pages takes more stack than threads of a pool have
    private val executor = Executors.newSingleThreadExecutor { Thread(null, it, "novel-plugin", STACK_SIZE) }

    private var engine: QuickJs? = null

    private var description: JsonElement? = null

    private fun loadedEngine(): QuickJs = engine ?: QuickJs.create().also { created ->
        try {
            created.set("host", NovelPluginHost::class.java, host)
            created.execute(getLibrary())
            description = created.ask("folivai.load(${getCode().toAsciiJson()})")
        } catch (e: Throwable) {
            created.close()
            throw e
        }
        engine = created
    }

    /** What the plugin tells about itself. */
    suspend fun describe(): JsonElement = run {
        val _ = loadedEngine()
        checkNotNull(description)
    }

    suspend fun call(method: String, arguments: JsonObject): JsonElement = run {
        loadedEngine().ask("folivai.call(${method.toAsciiJson()}, ${arguments.toString().escapeNonAscii()})")
    }

    private suspend fun <T> run(block: () -> T): T {
        val requests = PluginRequests(client)
        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { requests.cancel() }
            executor.execute {
                if (!continuation.isActive) return@execute
                host.requests = requests
                continuation.resumeWith(runCatching(block))
            }
        }
    }

    private fun QuickJs.ask(script: String): JsonElement {
        val answer = Json.decodeFromString<JsonObject>(evaluate(script) as String)
        answer["error"]?.let { throw NovelPluginException(it.content.orEmpty()) }
        return answer.getValue("value")
    }

    override fun close() {
        executor.execute { engine?.close() }
        executor.shutdown()
    }

    private companion object {
        const val STACK_SIZE = 8L * 1024 * 1024
    }
}

class NovelPluginException(message: String) : Exception(message)
