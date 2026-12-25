package eu.kanade.tachiyomi.source.novel

import android.content.SharedPreferences
import android.util.Base64
import androidx.core.content.edit
import eu.kanade.tachiyomi.source.sourcePreferences
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import logcat.LogPriority
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Headers
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.internal.http.HttpMethod
import tachiyomi.core.common.util.system.logcat
import java.io.IOException
import java.nio.charset.Charset
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * What the app offers to `novel-runtime`. The engine only passes strings well, and only those of ASCII characters, so
 * text goes through as JSON with the others escaped, and bytes as Base64.
 */
interface NovelPluginHost {
    fun startRequest(request: String): String

    /** @return the next response, or nothing after [timeout] milliseconds. It waits forever if that is negative. */
    fun awaitResponse(timeout: String): String
    fun bodyText(id: String, charset: String): String
    fun bodyBytes(id: String): String
    fun decode(bytes: String, charset: String): String
    fun encode(text: String, charset: String): String
    fun readStorage(key: String): String
    fun writeStorage(key: String, value: String)
    fun storageKeys(): String
    fun log(text: String)
    fun timeZone(): String
}

/** The requests made during one call of a plugin. */
class PluginRequests(private val client: OkHttpClient) {

    private class Body(val bytes: ByteArray, val charset: Charset)

    private val answers = LinkedBlockingQueue<String>()
    private val bodies = ConcurrentHashMap<String, Body>()
    private val calls = ConcurrentHashMap<String, Call>()
    private val lastId = AtomicInteger()

    @Volatile
    private var isCancelled = false

    fun start(json: String): String {
        val id = lastId.incrementAndGet().toString()
        try {
            val request = Json.decodeFromString<PluginRequest>(json)
            val requestClient = if (request.followRedirects) {
                client
            } else {
                client.newBuilder().followRedirects(false).followSslRedirects(false).build()
            }
            val call = requestClient.newCall(request.toRequest())
            calls[id] = call
            call.enqueue(Answer(id))
            if (isCancelled) call.cancel()
        } catch (e: IllegalArgumentException) {
            fail(id, e)
        }
        return id
    }

    private inner class Answer(private val id: String) : Callback {
        override fun onFailure(call: Call, e: IOException) = fail(id, e)

        override fun onResponse(call: Call, response: Response) {
            val bytes = try {
                response.use { it.body.bytes() }
            } catch (e: IOException) {
                fail(id, e)
                return
            }
            bodies[id] = Body(bytes, response.body.contentType()?.charset() ?: Charsets.UTF_8)
            val answer = PluginResponse(
                id = id,
                status = response.code,
                statusText = response.message,
                headers = response.headers.map { (name, value) -> listOf(name, value) },
                url = response.request.url.toString(),
            )
            answers.put(Json.encodeToString(answer).escapeNonAscii())
        }
    }

    private fun fail(id: String, error: Exception) {
        val answer = buildJsonObject {
            put("id", id)
            put("error", error.message ?: error.toString())
        }
        answers.put(answer.toString().escapeNonAscii())
    }

    fun await(timeout: Long): String =
        if (timeout < 0) answers.take() else answers.poll(timeout, TimeUnit.MILLISECONDS).orEmpty()

    fun text(id: String, charset: String): String {
        val body = bodies.getValue(id)
        return body.bytes.decode(if (charset.isEmpty()) body.charset else charsetOf(charset))
    }

    fun bytes(id: String): ByteArray = bodies.getValue(id).bytes

    fun cancel() {
        isCancelled = true
        calls.values.forEach { it.cancel() }
        answers.put("""{"cancelled":true}""")
    }
}

private const val CONTENT_TYPE = "Content-Type"

/** Those that depend on how the app sends a request. */
private val OWN_HEADERS = setOf("host", "connection", "content-length", "accept-encoding")

@Serializable
private class PluginRequest(
    val url: String,
    val method: String,
    val headers: List<List<String>>,
    val followRedirects: Boolean,
    val text: String? = null,
    val bytes: String? = null,
    val form: List<List<String>>? = null,
    val type: String? = null,
) {
    fun toRequest(): Request {
        val httpUrl = requireNotNull(url.toHttpUrlOrNull()) { "Not a web address: $url" }
        val requestHeaders = Headers.Builder()
        headers.forEach { (name, value) ->
            if (name.lowercase() !in OWN_HEADERS && (form == null || !name.equals(CONTENT_TYPE, ignoreCase = true))) {
                requestHeaders.addUnsafeNonAscii(name, value)
            }
        }
        val body = bodyOrNull()?.takeIf { HttpMethod.permitsRequestBody(method) }
        if (body != null && form == null && requestHeaders[CONTENT_TYPE] == null && type != null) {
            requestHeaders[CONTENT_TYPE] = type
        }
        return Request.Builder()
            .url(httpUrl)
            .headers(requestHeaders.build())
            .method(method, body ?: ByteArray(0).toRequestBody().takeIf { HttpMethod.requiresRequestBody(method) })
            .build()
    }

    private fun bodyOrNull(): RequestBody? = when {
        form != null && form.isEmpty() -> ByteArray(0).toRequestBody()
        form != null -> MultipartBody.Builder().setType(MultipartBody.FORM)
            .apply { form.forEach { (name, value) -> addFormDataPart(name, value) } }
            .build()
        text != null -> text.toByteArray().toRequestBody()
        bytes != null -> Base64.decode(bytes, Base64.DEFAULT).toRequestBody()
        else -> null
    }
}

@Serializable
private class PluginResponse(
    val id: String,
    val status: Int,
    val statusText: String,
    val headers: List<List<String>>,
    val url: String,
)

/** @param storage what the plugin keeps, apart from its [settings], which are in the preferences of its source. */
class AndroidNovelPluginHost(
    private val pluginId: String,
    private val storage: SharedPreferences,
    private val settings: SharedPreferences,
) : NovelPluginHost {

    lateinit var requests: PluginRequests

    override fun startRequest(request: String): String = requests.start(request)

    override fun awaitResponse(timeout: String): String = requests.await(timeout.toDouble().toLong())

    override fun bodyText(id: String, charset: String): String = requests.text(id, charset).toAsciiJson()

    override fun bodyBytes(id: String): String = requests.bytes(id).toBase64()

    override fun decode(bytes: String, charset: String): String =
        Base64.decode(bytes, Base64.DEFAULT).decode(charsetOf(charset)).toAsciiJson()

    override fun encode(text: String, charset: String): String =
        Json.decodeFromString<String>(text).toByteArray(charsetOf(charset)).toBase64()

    override fun readStorage(key: String): String {
        val setting = settings.all[Json.decodeFromString<String>(key)]
        if (setting != null) return buildJsonObject { put("value", setting.toJson()) }.toString().escapeNonAscii()
        return storage.getString(key, null).orEmpty()
    }

    override fun writeStorage(key: String, value: String) {
        val name = Json.decodeFromString<String>(key)
        when {
            name in settings -> settings.edit { putSetting(name, value) }
            value.isEmpty() -> storage.edit { remove(key) }
            else -> storage.edit { putString(key, value) }
        }
    }

    private fun SharedPreferences.Editor.putSetting(name: String, item: String) {
        val value = item.ifEmpty { null }?.let { Json.decodeFromString<JsonObject>(it)["value"] }
        when {
            value is JsonArray -> putStringSet(name, value.mapNotNull { it.content }.toSet())
            settings.all[name] is Boolean -> putBoolean(name, (value as? JsonPrimitive)?.booleanOrNull == true)
            value?.content != null -> putString(name, value.content)
            else -> remove(name)
        }
    }

    override fun storageKeys(): String = storage.all.keys.joinToString(",", "[", "]")

    override fun log(text: String) {
        logcat(LogPriority.DEBUG) { "$pluginId: ${Json.decodeFromString<String>(text)}" }
    }

    override fun timeZone(): String = TimeZone.getDefault().id

    private fun Any.toJson(): JsonElement = when (this) {
        is Boolean -> JsonPrimitive(this)
        is Set<*> -> buildJsonArray { this@toJson.forEach { add(JsonPrimitive(it.toString())) } }
        else -> JsonPrimitive(toString())
    }

    companion object {
        fun storageName(sourceId: Long) = "novel_plugin_$sourceId"

        fun settingsOf(sourceId: Long): SharedPreferences = sourcePreferences("source_$sourceId")
    }
}

internal val JsonElement.content: String? get() = (this as? JsonPrimitive)?.contentOrNull

internal fun String.toAsciiJson(): String = Json.encodeToString(this).escapeNonAscii()

/** For text that is JSON already. */
internal fun String.escapeNonAscii(): String {
    if (all { it.code < FIRST_TO_ESCAPE }) return this
    return buildString(length + length / 4) {
        this@escapeNonAscii.forEach { character ->
            if (character.code < FIRST_TO_ESCAPE) {
                append(character)
            } else {
                append("\\u").append(character.code.toString(16).padStart(4, '0'))
            }
        }
    }
}

private const val FIRST_TO_ESCAPE = 0x7F

private fun ByteArray.toBase64(): String = Base64.encodeToString(this, Base64.NO_WRAP)

private fun ByteArray.decode(charset: Charset): String = toString(charset).removePrefix("\uFEFF")

private fun charsetOf(name: String): Charset = try {
    Charset.forName(name)
} catch (_: IllegalArgumentException) {
    Charsets.UTF_8
}
