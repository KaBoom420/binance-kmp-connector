package io.github.kaboom420.binance

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel as EventQueue
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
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
 * One successful WebSocket API response. Treat the result as potentially sensitive.
 *
 * Binance documentation · [Spot WebSocket API](https://developers.binance.com/en/docs/products/spot/web-socket-api) · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/websocket-api-general-info) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/websocket-api-general-info)
 *
 * @property id Connection-local request identifier assigned by the connector.
 * @property status Exchange response status.
 * @property result Unmodified result, including arrays and explicit JSON null.
 * @property rateLimits Optional exchange counters with their original intervals and units.
 */
public class RpcReply internal constructor(
    public val id: String,
    public val status: Int,
    public val result: JsonElement,
    public val rateLimits: JsonArray,
) {
    /** Excludes all account and result fields. */
    override fun toString(): String = "RpcReply(id=$id, status=$status)"
}

private const val EVENT_CAPACITY = 256

/**
 * A single JSON WebSocket API connection. Use a product's scoped method, for example
 * [SpotApi.withWebSocket]. One reader dispatches responses by ID, so concurrent calls may finish
 * in any order. Requests are never replayed after a disconnect or a timeout.
 *
 * Binance documentation · [Spot WebSocket API](https://developers.binance.com/en/docs/products/spot/web-socket-api) · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/websocket-api-general-info) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/websocket-api-general-info)
 *
 * @property product The product fixed at connection time.
 */
public class RpcSession internal constructor(
    public val product: BinanceProduct,
    private val config: ApiConfig,
    private val socket: Duplex,
) {
    private val lock = Mutex()
    private val writer = Mutex()
    private val unsolicited = EventQueue<JsonObject>(EVENT_CAPACITY)
    private var listening = false
    private val pending = mutableMapOf<String, CompletableDeferred<JsonObject>>()
    private var sequence = 0L
    private var failure: BinanceException? = null

    /**
     * Unsolicited envelopes such as user updates and shutdown notifications. Start one collector
     * before subscribing. Collectors share a queue, so each event reaches only one collector.
     * Until the first collector starts, the queue keeps only the latest 256 events, so a session
     * used for requests alone stays open. Once a collector has started, a full queue terminates
     * the connection instead of silently dropping account changes.
     *
     * Binance documentation · [Spot user data](https://developers.binance.com/en/docs/products/spot/user-data-stream)
     */
    public val events: Flow<JsonObject> = unsolicited.receiveAsFlow().onStart {
        lock.withLock { listening = true }
    }

    /**
     * Send a registered RPC on this connection. The transport assigns its own ID and handles
     * signing. Cancelling a coroutine stops the wait. The exchange may still execute the request.
     *
     * Binance documentation · [Spot WebSocket API](https://developers.binance.com/en/docs/products/spot/web-socket-api) · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/websocket-api-general-info) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/websocket-api-general-info)
     *
     * @param operation A WebSocket API operation belonging to [product].
     * @param parameters JSON arguments without envelope, timestamp, API key or signature.
     * @return The matching response including server rate limits.
     * @throws BinanceException.AccessDenied When the client's production permissions are insufficient.
     * @throws BinanceException.Rejected If the exchange rejects the call.
     * @throws BinanceException.Transport For lost connections and unknown outcomes, including timeouts.
     */
    public suspend fun request(
        operation: ApiOperation,
        parameters: JsonObject = JsonObject(emptyMap()),
    ): RpcReply {
        currentCoroutineContext().ensureActive()
        operation.checkRegistration(ApiSurface.RPC)
        require(operation.product == product) { "WebSocket operation belongs to another product" }
        val values = JsonObject(parameters.toMap())
        config.validate(operation, values)
        val reply = CompletableDeferred<JsonObject>()
        val id = lock.withLock {
            failure?.let { throw it }
            check(pending.size < 256) { "Too many pending RPCs on this connection" }
            (++sequence).toString().also { pending[it] = reply }
        }
        try {
            val response = withTimeoutOrNull(config.socketTimeout) {
                writer.withLock {
                    lock.withLock { failure?.let { throw it } }
                    val message = rpcEnvelope(operation, values, config, id)
                    currentCoroutineContext().ensureActive()
                    socketIo { socket.send(message) }
                }
                reply.await()
            } ?: throw BinanceException.Transport()
            return decode { parseReply(operation, id, response) }
        } finally {
            // Cancellation must also free this ID. A late reply cannot satisfy a later request.
            withContext(NonCancellable) {
                lock.withLock { pending.remove(id) }
                reply.cancel()
            }
        }
    }

    internal suspend fun readLoop() {
        var problem: BinanceException = BinanceException.Transport()
        try {
            while (true) {
                currentCoroutineContext().ensureActive()
                val message = socketIo { socket.receive() }
                val envelope = decode { parsePayload(message).jsonObject }
                val id = envelope["id"]
                when {
                    id == null || id === JsonNull -> {
                        if ("error" in envelope || "status" in envelope) {
                            throw BinanceException.Protocol(errorCode(envelope))
                        }
                        deliver(envelope)
                    }
                    id is JsonPrimitive -> lock.withLock {
                        val number = id.content.toLongOrNull() ?: throw BinanceException.Protocol()
                        if (number !in 1..sequence || id.content != number.toString()) throw BinanceException.Protocol()
                        pending.remove(id.content)?.complete(envelope)
                    }
                    else -> throw BinanceException.Protocol()
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: BinanceException) {
            problem = error
        } finally {
            withContext(NonCancellable) { terminate(problem) }
        }
    }

    private suspend fun deliver(envelope: JsonObject) {
        if (unsolicited.trySend(envelope).isSuccess) return
        // Eviction and the first subscription must be ordered. The collector may have
        // started draining the full queue while the reader was waiting for this lock.
        lock.withLock {
            if (unsolicited.trySend(envelope).isSuccess) return
            if (listening) throw BinanceException.Protocol()
            unsolicited.tryReceive()
            if (unsolicited.trySend(envelope).isFailure) throw BinanceException.Transport()
        }
    }

    private suspend fun terminate(problem: BinanceException) {
        val unresolved = lock.withLock {
            if (failure != null) return
            failure = problem
            pending.values.toList().also { pending.clear() }
        }
        unsolicited.close(problem)
        unresolved.forEach { it.completeExceptionally(problem) }
        socket.close()
    }
}

private fun errorCode(envelope: JsonObject): Int? =
    ((envelope["error"] as? JsonObject)?.get("code") as? JsonPrimitive)?.intOrNull

private fun parseReply(operation: ApiOperation, id: String, response: JsonObject): RpcReply {
    val status = response.getValue("status").jsonPrimitive.intOrNull ?: throw BinanceException.Protocol()
    val code = errorCode(response)
    if (status !in 200..299 || response["error"]?.let { it !== JsonNull } == true) {
        throw BinanceException.Rejected(operation, status, code, Usage())
    }
    val limits = response["rateLimits"] ?: JsonArray(emptyList())
    require(limits is JsonArray)
    return RpcReply(id, status, response.getValue("result"), limits)
}

internal fun rpcEnvelope(
    operation: ApiOperation,
    values: JsonObject,
    config: ApiConfig,
    id: String,
): String {
    val params = values.toMutableMap()
    if (operation.security == ApiSecurity.API_KEY || operation.security == ApiSecurity.SIGNED) {
        val key = requireNotNull(config.credentials) { "WebSocket operation requires credentials" }
        params["apiKey"] = JsonPrimitive(key.apiKey)
        if (operation.security == ApiSecurity.SIGNED) {
            if (operation.route == "session.logon") {
                require(key.algorithm == SigningAlgorithm.ED25519) { "Session logon requires an Ed25519 key" }
            }
            if (operation.timing.endsWith('W')) {
                params["recvWindow"] = JsonPrimitive(config.receiveWindow.inWholeMilliseconds)
            }
            params["timestamp"] = JsonPrimitive(config.clock.now().toEpochMilliseconds())
            // The WebSocket API signs sorted, unescaped UTF-8. REST signs the encoded query.
            val payload = params.keys.sorted().joinToString("&") { name ->
                "$name=${params.getValue(name).wireText()}"
            }
            params["signature"] = JsonPrimitive(key.signature(payload))
        }
    }
    return buildJsonObject {
        put("id", id)
        put("method", operation.route)
        if (params.isNotEmpty()) put("params", JsonObject(params))
    }.toString()
}

private fun rpcUrl(product: BinanceProduct, environment: Environment): String {
    if (environment == Environment.DEMO) {
        require(product == BinanceProduct.SPOT) { "This WebSocket API has no supported Demo endpoint" }
        return "wss://demo-ws-api.binance.com/ws-api/v3"
    }
    return when (product) {
        BinanceProduct.SPOT -> "wss://ws-api.binance.com/ws-api/v3"
        BinanceProduct.USD_FUTURES -> "wss://ws-fapi.binance.com/ws-fapi/v1"
        BinanceProduct.COIN_FUTURES -> "wss://ws-dapi.binance.com/ws-dapi/v1"
        else -> throw IllegalArgumentException("This product has no WebSocket RPC API")
    }
}

internal suspend fun <T> BinanceClient.withRpc(product: BinanceProduct, block: suspend (RpcSession) -> T): T {
    ensureOpen()
    val url = rpcUrl(product, config.environment)
    return coroutineScope {
        val connection = socketIo { transport.connect(url) }
        val session = RpcSession(product, config, connection)
        val reader = launch(start = CoroutineStart.UNDISPATCHED) { session.readLoop() }
        try {
            block(session)
        } finally {
            reader.cancel()
        }
    }
}

internal suspend inline fun <T> socketIo(block: () -> T): T = try {
    block()
} catch (error: BinanceException) {
    throw error
} catch (_: Exception) {
    currentCoroutineContext().ensureActive()
    throw BinanceException.Transport()
}
