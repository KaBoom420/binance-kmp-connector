package io.github.kaboom420.binance

import kotlin.uuid.Uuid
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * A single validated WebSocket subscription built by [Channels].
 * The actual name can contain a listen key and is never included in [toString].
 *
 * Binance documentation · [Spot streams](https://developers.binance.com/en/docs/products/spot/web-socket-streams) · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/websocket-market-streams/Connect) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/websocket-market-streams/Connect)
 *
 * @property operation Public, credential-free template of the subscription.
 */
public class StreamTopic internal constructor(public val operation: ApiOperation, internal val wire: String) {
    /** Name of a public channel, or null when authentication or a listen key is required. */
    public val publicName: String? get() = wire.takeIf { operation.security == ApiSecurity.PUBLIC }

    /** Describe the template without exposing a private token. */
    override fun toString(): String = "StreamTopic($operation)"
}

/**
 * A message associated with the exact [topic] supplied by the collector.
 *
 * Binance documentation · [Spot streams](https://developers.binance.com/en/docs/products/spot/web-socket-streams) · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/websocket-market-streams/Connect) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/websocket-market-streams/Connect)
 *
 * @property topic Source subscription. Use reference equality to distinguish private subscriptions.
 * @property data Original event object or array, without the combined stream wrapper.
 */
public class TopicEvent internal constructor(public val topic: StreamTopic, public val data: JsonElement) {
    /** Report only the subscription type. */
    override fun toString(): String = "TopicEvent($topic)"
}

private fun validStreamPart(value: String): Boolean =
    value.length in 1..128 && value != "." && value != ".." &&
        value.all { it.isLetterOrDigit() || it == '_' || it == '.' || it == '-' }
private val MARKET_ID: Regex = Regex("[0-9]{1,40}")

internal fun topic(operation: ApiOperation, values: JsonObject): StreamTopic {
    operation.checkRegistration(ApiSurface.STREAM)
    var wire = operation.route
    for (field in operation.parameters) {
        val value = values[field.name]?.wireText()
        if (value == null) {
            require(!field.required) { "Missing stream parameter ${field.name}" }
            wire = wire.replace("@{${field.name}}", "").replace("{${field.name}}", "")
            continue
        }
        if (field.name == "listenKey") {
            ListenKey(value)
        } else {
            require(validStreamPart(value)) { "Invalid stream component" }
        }
        if (field.name == "marketId") require(MARKET_ID.matches(value)) { "Invalid market ID" }
        val normalized = when (field.name) {
            "symbol", "pair", "underlying" -> if (operation.product == BinanceProduct.STOCKS) {
                value.uppercase()
            } else {
                value.lowercase()
            }
            "contractType" -> value.lowercase()
            else -> value
        }
        if (field.allowedValues.isNotEmpty()) {
            require(field.allowedValues.any { it == normalized || it == value }) {
                "Unsupported ${field.name} for $operation"
            }
        }
        wire = wire.replace("{${field.name}}", normalized)
    }
    check('{' !in wire && '}' !in wire)
    return StreamTopic(operation, wire)
}

private enum class Delivery { COMBINED, SUBSCRIBE, SAPI }
private data class Destination(val base: String, val delivery: Delivery, val security: ApiSecurity)

internal fun ApiConfig.futuresBase(product: BinanceProduct, group: String): String {
    val prefix = if (environment == Environment.DEMO) "demo-" else ""
    return when (product) {
        BinanceProduct.USD_FUTURES -> {
            check(group == "public" || group == "market" || group == "private")
            "wss://${prefix}fstream.binance.com/$group"
        }
        BinanceProduct.COIN_FUTURES -> "wss://${prefix}dstream.binance.com"
        else -> error("Expected a Futures product")
    }
}

private fun destination(config: ApiConfig, op: ApiOperation): Destination {
    op.checkRegistration(ApiSurface.STREAM)
    val demo = config.environment == Environment.DEMO
    val prefix = if (demo) "demo-" else ""
    if (demo) {
        require(op.product in setOf(BinanceProduct.SPOT, BinanceProduct.USD_FUTURES, BinanceProduct.COIN_FUTURES)) {
            "This product has no supported Demo stream"
        }
    }
    val base = when (op.product) {
        BinanceProduct.SPOT -> "wss://${prefix}stream.binance.com:9443"
        BinanceProduct.USD_FUTURES, BinanceProduct.COIN_FUTURES -> config.futuresBase(op.product, op.group)
        BinanceProduct.OPTIONS -> config.futuresBase(BinanceProduct.USD_FUTURES, op.group)
        BinanceProduct.STOCKS, BinanceProduct.STOCK_OPTIONS -> "wss://nbstream.binance.com/equity"
        BinanceProduct.ALPHA -> return Destination(
            "wss://nbstream.binance.com/w3w/wsa/stream", Delivery.SUBSCRIBE, op.security,
        )
        BinanceProduct.PREDICTION -> return Destination(SAPI_HOST, Delivery.SAPI, op.security)
        else -> throw IllegalArgumentException("Unregistered WebSocket product")
    }
    return Destination(base, Delivery.COMBINED, op.security)
}

// Single typed feeds use the direct endpoint to avoid a combined envelope on every tick.
// Both forms resolve the registered topic, destination and client lifetime in this file.
internal fun BinanceClient.singleTopic(topic: StreamTopic): Flow<JsonElement> {
    val route = destination(config, topic.operation)
    check(route.delivery == Delivery.COMBINED && route.security == ApiSecurity.PUBLIC)
    return frames("${route.base}/ws/${topic.wire.replace("+", "%2B")}")
}

internal fun BinanceClient.frames(url: String): Flow<JsonElement> = flow {
    ensureOpen()
    val upstream = flow { emitAll(transport.socket(url)) }.catch { failure ->
        when (failure) {
            is CancellationException, is BinanceException -> throw failure
            is Exception -> throw BinanceException.Transport()
            else -> throw failure
        }
    }
    emitAll(upstream.map(::framePayload))
}

private fun framePayload(text: String): JsonElement = decode {
    val data = parsePayload(text)
    val code = ((data as? JsonObject)?.get("code") as? JsonPrimitive)?.intOrNull
    if (code != null) throw BinanceException.Protocol(code)
    data
}

internal fun marketStream(client: BinanceClient, topics: List<StreamTopic>): Flow<TopicEvent> {
    require(topics.isNotEmpty()) { "At least one stream is required" }
    val groups = topics.groupBy { destination(client.config, it.operation) }
    val connections = groups.flatMap { (route, subscriptions) ->
        require(subscriptions.distinctBy { it.wire }.size == subscriptions.size) { "Duplicate channel" }
        if (route.delivery == Delivery.SAPI) {
            requireNotNull(client.config.credentials?.secret) { "This stream requires HMAC credentials" }
        }
        subscriptions.chunked(100).map { chunk ->
            val names = chunk.associateBy { it.wire }
            when (route.delivery) {
                Delivery.SAPI -> sapiEvents(client, names.keys.toList()) { name, data ->
                    TopicEvent(names.getValue(name), data)
                }
                else -> streamGroup(client, route, names)
            }
        }
    }
    return if (connections.size == 1) connections.first() else connections.merge()
}

private fun streamGroup(
    client: BinanceClient,
    route: Destination,
    names: Map<String, StreamTopic>,
): Flow<TopicEvent> {
    val frames = if (route.delivery == Delivery.SUBSCRIBE) {
        flow {
            client.ensureOpen()
            socketIo { client.transport.connect(route.base) }.use { socket ->
                socketIo { socket.send(subscription("SUBSCRIBE", names.keys, 1)) }
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val envelope = decode { framePayload(socketIo { socket.receive() }).jsonObject }
                    if (!acknowledgement(envelope, 1)) emit(envelope)
                }
            }
        }
    } else {
        val joined = names.keys.joinToString("/") { it.replace("+", "%2B") }
        client.frames("${route.base}/stream?streams=$joined")
    }
    return frames.map { raw ->
        decode {
            val envelope = raw.jsonObject
            val name = envelope.getValue("stream").jsonPrimitive.content
            val source = names.getValue(name)
            val data = envelope.getValue("data")
            require(data !is JsonPrimitive)
            TopicEvent(source, data)
        }
    }.onCompletion { cause ->
        if (cause == null) throw BinanceException.Transport()
    }
}

internal fun subscription(method: String, names: Collection<String>, id: Int): String = buildJsonObject {
    put("method", method)
    put("params", JsonArray(names.map { JsonPrimitive(it) }))
    put("id", id)
}.toString()

internal fun acknowledgement(envelope: JsonObject, expected: Int): Boolean {
    val code = (envelope["code"] as? JsonPrimitive)?.intOrNull
    if (code != null && code != 0) throw BinanceException.Protocol(code)
    if ("id" !in envelope) return false
    val id = (envelope["id"] as? JsonPrimitive)?.intOrNull
    if (id != expected || envelope["result"] !== JsonNull) throw BinanceException.Protocol()
    return true
}

private const val SAPI_HOST = "wss://api.binance.com/sapi/wss"

internal fun <T> sapiEvents(
    client: BinanceClient,
    names: List<String>,
    decodeEvent: (String, JsonElement) -> T,
): Flow<T> = flow {
    client.ensureOpen()
    val config = client.config
    require(config.environment == Environment.PRODUCTION) { "SAPI streams are unavailable in Demo" }
    val key = requireNotNull(config.credentials) { "An API key is required for SAPI streams" }
    val secret = requireNotNull(key.secret) { "SAPI streams require an HMAC secret" }
    val nonce = Uuid.random().toString().replace("-", "")
    val timestamp = config.clock.now().toEpochMilliseconds()
    val combined = names.joinToString("|")
    val payload = "random=$nonce&recvWindow=${config.receiveWindow.inWholeMilliseconds}&timestamp=$timestamp&topic=$combined"
    val url = "$SAPI_HOST?$payload&signature=${sign(secret, payload)}"
    socketIo { client.transport.connect(url, key.apiKey) }.use { socket ->
        coroutineScope {
            val pings = launch {
                while (true) {
                    delay(30_000)
                    socketIo { socket.ping() }
                }
            }
            try {
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val raw = socketIo { socket.receive() }
                    val message = decode { parsePayload(raw).jsonObject }
                    val code = (message["code"] as? JsonPrimitive)?.intOrNull
                    if (code != null && code != 0) throw BinanceException.Protocol(code)
                    if ((message["type"] as? JsonPrimitive)?.content == "COMMAND") {
                        if (message["data"] != JsonPrimitive("SUCCESS")) throw BinanceException.Protocol()
                        continue
                    }
                    val event = decode {
                        val name = message.getValue("topic").jsonPrimitive.content
                        require(name in names)
                        val content = message.getValue("data")
                        val data = if (content is JsonPrimitive) parsePayload(content.content) else content
                        decodeEvent(name, data)
                    }
                    emit(event)
                }
            } finally {
                pings.cancel()
            }
        }
    }
}
