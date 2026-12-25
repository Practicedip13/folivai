package eu.kanade.tachiyomi

import eu.kanade.tachiyomi.network.NetworkHelper
import io.mockk.every
import io.mockk.mockk
import okhttp3.OkHttpClient
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/**
 * Stands in for every website [client] asks, over a real connection so the app's own interceptors run. It answers with
 * what was queued, and is offline when nothing is.
 */
class FakeServer : AutoCloseable {

    data class Request(val path: String, val headers: Map<String, String>, val body: String) {
        fun header(name: String) = headers[name.lowercase()]
    }

    private data class Answer(val body: String, val code: Int, val headers: Map<String, String>)

    private val answers = ConcurrentLinkedDeque<Answer>()
    private val socket = ServerSocket(0, 50, InetAddress.getLoopbackAddress())

    val requests = CopyOnWriteArrayList<Request>()

    val client: OkHttpClient = OkHttpClient.Builder()
        .addInterceptor { chain ->
            if (answers.isEmpty()) throw IOException("offline")
            val url = chain.request().url.newBuilder()
                .scheme("http").host(socket.inetAddress.hostAddress!!).port(socket.localPort)
                .build()
            chain.proceed(chain.request().newBuilder().url(url).build())
        }
        .build()

    val networkHelper: NetworkHelper = mockk { every { client } returns this@FakeServer.client }

    init {
        thread(isDaemon = true) {
            while (!socket.isClosed) {
                try {
                    socket.accept().use(::handle)
                } catch (_: IOException) {
                    // Closed, or the client left
                }
            }
        }
    }

    fun answer(body: String, code: Int = 200, headers: Map<String, String> = emptyMap()) {
        answers += Answer(body.trimIndent(), code, headers)
    }

    private fun handle(connection: Socket) {
        val input = connection.getInputStream().buffered()
        fun readLine() = buildString {
            while (true) {
                val char = input.read().takeIf { it >= 0 }?.toChar() ?: break
                if (char == '\n') break
                if (char != '\r') append(char)
            }
        }

        val path = readLine().split(' ')[1]
        val headers = generateSequence { readLine().ifEmpty { null } }
            .associate { it.substringBefore(':').lowercase() to it.substringAfter(':').trim() }
        val body = if (headers["transfer-encoding"] == "chunked") {
            buildString {
                while (true) {
                    val size = readLine().toInt(16)
                    append(input.readNBytes(size).decodeToString())
                    val _ = readLine()
                    if (size == 0) break
                }
            }
        } else {
            input.readNBytes(headers["content-length"]?.toInt() ?: 0).decodeToString()
        }
        requests += Request(path, headers, body)

        val answer = answers.poll() ?: return
        val content = answer.body.toByteArray()
        val head = buildString {
            append("HTTP/1.1 ${answer.code} Answer\r\nContent-Length: ${content.size}\r\nConnection: close\r\n")
            answer.headers.forEach { (name, value) -> append("$name: $value\r\n") }
            append("\r\n")
        }
        connection.getOutputStream().run {
            write(head.toByteArray() + content)
            flush()
        }
    }

    override fun close() = socket.close()

    companion object {
        /** What a login leaves behind, valid for as long as a test runs. */
        const val TOKENS = """{"accessToken":"access","refreshToken":"refresh","expiresAt":4102444800000}"""
    }
}
