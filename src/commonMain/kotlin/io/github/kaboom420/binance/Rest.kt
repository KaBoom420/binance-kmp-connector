package io.github.kaboom420.binance

import io.ktor.http.encodeURLParameter
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import org.kotlincrypto.macs.hmac.sha2.HmacSHA256

internal val json = Json { ignoreUnknownKeys = true }

internal fun parsePayload(body: String): JsonElement = json.parseToJsonElement(body).also {
    require(it is JsonArray || it is JsonObject) { "Expected a Binance JSON object or array" }
}

internal class Request(val verb: Verb, val url: String, val key: String?) {
    override fun toString(): String = "Request($verb, [redacted])"
}

internal class Reply(val status: Int, val body: String, val headers: Map<String, String>)

internal class Rest(private val config: BinanceConfig, private val transport: Transport) {
    fun prepare(endpoint: Endpoint, parameters: Map<String, String>): Request {
        val path = requireNotNull(endpoint.path(config.product)) { "Endpoint unavailable for this product" }
        if (endpoint.demoOnly && config.environment != Environment.DEMO) throw BinanceException.DemoOnly(endpoint)
        val params = parameters.toMutableMap()
        require(params.keys.all { PARAMETER.matches(it) && it.lowercase() !in RESERVED }) {
            "Parameter names must be non-reserved Binance identifiers"
        }
        endpoint.validate(config.product, params)

        val credentials = if (endpoint.authentication == Authentication.PUBLIC) null
        else requireNotNull(config.credentials) { "Endpoint requires credentials" }

        val secret = if (endpoint.authentication == Authentication.SIGNED) {
            params["recvWindow"] = config.receiveWindow.inWholeMilliseconds.toString()
            params["timestamp"] = config.clock.now().toEpochMilliseconds().toString()
            requireNotNull(credentials?.secret) { "Endpoint requires a signing secret" }
        } else null

        // Sign exactly the bytes sent on the wire. In particular, keep the order of batch JSON.
        val payload = params.entries.joinToString("&") { (k, v) -> "$k=${v.encodeURLParameter()}" }
        val url = buildString {
            append(config.restBase)
            append(path)
            if (payload.isNotEmpty()) append('?').append(payload)
            if (secret != null) append("&signature=").append(sign(secret, payload))
        }
        return Request(endpoint.verb, url, credentials?.apiKey)
    }

    suspend fun call(endpoint: Endpoint, parameters: Map<String, String>): BinanceResponse<JsonElement> {
        currentCoroutineContext().ensureActive()
        val request = prepare(endpoint, parameters)
        val reply = try {
            transport.execute(request)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (problem: BinanceException) {
            throw problem
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            // Transport exceptions can contain the URL, including a signature or listen key.
            throw BinanceException.Transport()
        }
        val usage = usage(reply.headers)
        val data = try {
            parsePayload(reply.body)
        } catch (_: IllegalArgumentException) {
            if (reply.status !in 200..299) throw BinanceException.Api(reply.status, null, usage, endpoint)
            throw BinanceException.Protocol()
        }
        val code = ((data as? JsonObject)?.get("code") as? JsonPrimitive)?.intOrNull
        if (reply.status !in 200..299 || (code != null && code < 0)) {
            throw BinanceException.Api(reply.status, code, usage, endpoint)
        }
        return BinanceResponse(data, usage)
    }
}

private val PARAMETER = Regex("[a-zA-Z][a-zA-Z0-9_]*")
private val RESERVED = setOf("timestamp", "recvwindow", "signature", "apikey", "secret", "secretkey")

internal fun sign(secret: String, payload: String): String {
    val key = secret.encodeToByteArray()
    return try {
        HmacSHA256(key).doFinal(payload.encodeToByteArray()).toHexString()
    } finally {
        key.fill(0)
    }
}

internal fun usage(headers: Map<String, String>): Usage {
    val weight = mutableMapOf<String, Long>()
    val orders = mutableMapOf<String, Long>()
    var retryAfter: Long? = null
    for ((name, value) in headers) {
        val header = name.lowercase()
        val count = value.toLongOrNull()?.takeIf { it >= 0 } ?: continue
        when {
            header.startsWith("x-mbx-used-weight-") -> weight[header.removePrefix("x-mbx-used-weight-")] = count
            header.startsWith("x-mbx-order-count-") -> orders[header.removePrefix("x-mbx-order-count-")] = count
            header == "retry-after" -> retryAfter = count
        }
    }
    return Usage(weight, orders, retryAfter?.seconds)
}

internal inline fun <T> decode(block: () -> T): T = try {
    block()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (problem: BinanceException) {
    throw problem
} catch (_: Exception) {
    throw BinanceException.Protocol()
}
