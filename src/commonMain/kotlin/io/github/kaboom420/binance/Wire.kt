package io.github.kaboom420.binance

import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import org.kotlincrypto.macs.hmac.sha2.HmacSHA256

internal val json = Json { ignoreUnknownKeys = true }

internal fun parsePayload(body: String): JsonElement = json.parseToJsonElement(body).also {
    require(it is JsonArray || it is JsonObject) { "Expected a Binance JSON object or array" }
}

internal class Request(
    val verb: Verb,
    val url: String,
    val key: String?,
    val headers: Map<String, String> = emptyMap(),
    val body: String? = null,
) {
    override fun toString(): String = "Request($verb, [redacted])"
}

internal class Reply(val status: Int, val body: String, val headers: Map<String, String>)

internal fun sign(secret: String, payload: String): String {
    // Clears only this temporary copy. The secret itself stays in memory as a String.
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
