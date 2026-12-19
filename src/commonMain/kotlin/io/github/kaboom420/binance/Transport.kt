package io.github.kaboom420.binance

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.client.request.header
import io.ktor.client.request.prepareRequest
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpMethod
import io.ktor.utils.io.readBuffer
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.io.readByteArray

internal interface Duplex : AutoCloseable {
    suspend fun send(text: String)
    suspend fun receive(): String
    suspend fun ping()
}

internal interface Transport : AutoCloseable {
    suspend fun execute(request: Request): Reply
    fun socket(url: String): Flow<String> = flow {
        connect(url).use { session ->
            while (true) {
                currentCoroutineContext().ensureActive()
                emit(session.receive())
            }
        }
    }
    suspend fun connect(url: String, key: String? = null): Duplex = throw BinanceException.Transport()
}

internal expect fun platformClient(): HttpClient

internal fun HttpClientConfig<*>.connectorDefaults() {
    followRedirects = false
    expectSuccess = false
    install(HttpTimeout) {
        connectTimeoutMillis = 10_000
        requestTimeoutMillis = 20_000
    }
    install(WebSockets)
}

private const val MAX_BODY_BYTES: Long = 16L * 1024 * 1024

internal class KtorTransport(private val client: HttpClient = platformClient()) : Transport {
    override suspend fun execute(request: Request): Reply = client.prepareRequest(request.url) {
        method = HttpMethod.parse(request.verb.name)
        request.key?.let { header("X-MBX-APIKEY", it) }
        request.headers.forEach { (name, value) -> header(name, value) }
        request.body?.let { setBody(it.encodeToByteArray()) }
    }.execute { response ->
        val bytes = response.bodyAsChannel().readBuffer(MAX_BODY_BYTES + 1).readByteArray()
        if (bytes.size > MAX_BODY_BYTES) throw BinanceException.Protocol()
        val headers = response.headers.entries().associate { it.key to it.value.first() }
        Reply(response.status.value, bytes.decodeToString(throwOnInvalidSequence = true), headers)
    }

    override suspend fun connect(url: String, key: String?): Duplex {
        val session = client.webSocketSession(urlString = url) {
            key?.let { header("X-MBX-APIKEY", it) }
        }
        return object : Duplex {
            override suspend fun send(text: String) {
                val frame = Frame.Text(text)
                require(frame.data.size <= MAX_BODY_BYTES) { "WebSocket message too large" }
                session.send(frame)
            }

            override suspend fun ping() {
                session.send(Frame.Ping(ByteArray(0)))
            }

            override suspend fun receive(): String {
                for (frame in session.incoming) {
                    if (frame.data.size > MAX_BODY_BYTES) throw BinanceException.Protocol()
                    when (frame) {
                        is Frame.Text -> return frame.readText()
                        is Frame.Binary -> throw BinanceException.Protocol()
                        else -> Unit
                    }
                }
                // A graceful close can lose just as many pending replies as a reset.
                throw BinanceException.Transport()
            }

            override fun close() {
                session.cancel()
            }
        }
    }

    override fun close() {
        client.coroutineContext.cancel()
        client.close()
    }
}
