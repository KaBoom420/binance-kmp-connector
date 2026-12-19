package io.github.kaboom420.binance

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Entry point for one Futures product and environment. The client owns its HTTP pool and
 * shares it across coroutines. Each WebSocket collector owns its own subscription. Close the
 * client after its consumers finish. Reuse an instance for related requests.
 *
 * The default client performs public reads without credentials. Order entry and signed account
 * changes require [Environment.DEMO]. The connector never retries a batch or splits it.
 *
 * @see BinanceConfig
 */
public class BinanceFutures internal constructor(
    private val config: BinanceConfig,
    private val transport: Transport,
) : AutoCloseable {
    /**
     * Create a client using the current platform's Ktor engine. Construction makes no API calls.
     *
     * @param config Immutable host family, credentials, receive window and clock.
     */
    public constructor(config: BinanceConfig = BinanceConfig()) : this(config, KtorTransport())

    private val closed = MutableStateFlow(false)
    private val rest = Rest(config, transport)

    /** Keyless queries for quotes, candles, executions, funding and contract information. */
    public val market: MarketData = MarketData(this)
    /** Cold public and private WebSocket flows. A subscription starts on collection. */
    public val streams: FuturesStreams = FuturesStreams(config, transport, ::ensureOpen)
    /** Signed account reads, demo order helpers and the user-data listen-key lifecycle. */
    public val account: Account = Account(this)
    /** Create, amend and cancel independent groups of demo orders. */
    public val batches: BatchOrders = BatchOrders(this)

    /**
     * Run one route from the closed [Endpoint] catalogue. The client owns the host, HTTP verb,
     * API key, timestamp, receive window, encoding and signature. Request parameters are sent in
     * the query string. Do not pre-encode values or add your own authentication parameters.
     *
     * @param endpoint Operation supported by the configured [Product].
     * @param parameters Wire names mapped to raw, unescaped values. Use compact JSON for list fields.
     * @return The original JSON object or array and any usage headers.
     * @throws IllegalStateException If this client is closed.
     * @throws IllegalArgumentException For a missing credential, required field or unsupported route.
     * @throws BinanceException.DemoOnly For a signed mutation on production.
     * @throws BinanceException.Api For HTTP or exchange errors.
     * @throws BinanceException.Protocol If the response cannot be decoded.
     * @throws BinanceException.Transport When the request outcome could not be established.
     * @sample io.github.kaboom420.binance.readRawStatistics
     */
    public suspend fun request(
        endpoint: Endpoint,
        parameters: Map<String, String> = emptyMap(),
    ): BinanceResponse<JsonElement> {
        ensureOpen()
        return rest.call(endpoint, parameters)
    }

    private fun ensureOpen() {
        check(!closed.value) { "BinanceFutures is closed" }
    }

    /**
     * Release the underlying HTTP pool and cancel open connections. Safe to call more than once.
     * Closing the client does not cancel server-side orders or delete a listen key.
     */
    override fun close() {
        if (closed.compareAndSet(expect = false, update = true)) transport.close()
    }
}

/**
 * Account operations for the client's configured product. Signed requests require a key and
 * HMAC secret. Listen-key calls use an API key alone. Callers must protect all response data.
 *
 * Requests use [BinanceFutures.request] and share its error and cancellation behavior.
 * The client never creates a private data stream automatically.
 */
public class Account internal constructor(private val client: BinanceFutures) {
    /**
     * Fetch the signed account summary, including balances and positions.
     *
     * @return A product-specific account object as JSON.
     */
    public suspend fun information(): BinanceResponse<JsonElement> = client.request(Endpoint.ACCOUNT)

    /**
     * Fetch per-asset Futures balances for the authenticated account.
     *
     * @return Balance entries in the exchange's JSON representation.
     */
    public suspend fun balances(): BinanceResponse<JsonElement> = client.request(Endpoint.BALANCE)

    /**
     * Read position risk data, optionally scoped to one [symbol].
     *
     * @return The original position rows. Hedge mode may return multiple rows for one contract.
     */
    public suspend fun positions(symbol: Symbol? = null): BinanceResponse<JsonElement> =
        client.request(Endpoint.POSITIONS, optionalSymbol(symbol))

    /**
     * List open regular orders for [symbol], or across contracts if omitted.
     * A query without a symbol may consume more weight. Conditional orders have separate endpoints.
     */
    public suspend fun openOrders(symbol: Symbol? = null): BinanceResponse<JsonElement> =
        client.request(Endpoint.OPEN_ORDERS, optionalSymbol(symbol))

    /**
     * Query one order to verify its current status after a submission or an interruption.
     *
     * @param symbol Contract that owns the order ID.
     * @param orderId Positive ID assigned by Binance. For client IDs, use [Endpoint.ORDER] with `origClientOrderId`.
     * @return Raw order details including its current status and any executed quantity.
     */
    public suspend fun order(symbol: Symbol, orderId: Long): BinanceResponse<JsonElement> =
        client.request(Endpoint.ORDER, orderParams(symbol, orderId))

    /**
     * Submit a good-till-canceled demo limit order for a one-way account.
     *
     * @param symbol Contract selected from [MarketData.exchangeInfo].
     * @param side Buy or sell direction.
     * @param quantity Positive fixed-point order quantity in symbol units.
     * @param price Positive fixed-point limit price in the symbol's quote currency.
     * @param clientOrderId Caller-assigned reference for subsequent reconciliation.
     * @return Raw exchange response. Verify fills separately through [orderUpdates] or [order].
     * @throws BinanceException.DemoOnly When the client points to production.
     * @throws IllegalArgumentException For malformed fields or missing credentials.
     */
    public suspend fun demoLimitOrder(
        symbol: Symbol,
        side: Side,
        quantity: Decimal,
        price: Decimal,
        clientOrderId: String,
    ): BinanceResponse<JsonElement> {
        require(CLIENT_ORDER_ID.matches(clientOrderId)) { "Invalid client order ID" }
        require(quantity.isOrderValue() && price.isOrderValue()) { "Expected positive fixed-point order values" }
        return client.request(
            Endpoint.NEW_ORDER,
            mapOf(
                "symbol" to symbol.value,
                "side" to side.name,
                "type" to "LIMIT",
                "timeInForce" to "GTC",
                "quantity" to quantity.text,
                "price" to price.text,
                "newClientOrderId" to clientOrderId,
            ),
        )
    }

    /**
     * Cancel a single demo order identified by [symbol] and its positive exchange [orderId].
     *
     * @return The server's JSON response. A concurrent fill can race the cancellation.
     * @throws BinanceException.DemoOnly For any production client.
     */
    public suspend fun cancelDemoOrder(symbol: Symbol, orderId: Long): BinanceResponse<JsonElement> =
        client.request(Endpoint.CANCEL_ORDER, orderParams(symbol, orderId))

    /**
     * Request a private data session using the configured API key. The server may return an existing key.
     *
     * @return A sensitive [ListenKey] for [FuturesStreams.userData] or [orderUpdates].
     * @see keepUserStream
     * @see closeUserStream
     */
    public suspend fun startUserStream(): BinanceResponse<ListenKey> = client.request(Endpoint.START_USER_STREAM).map {
        decode {
            val key = it.jsonObject.getValue("listenKey").jsonPrimitive
            require(key.isString)
            ListenKey(key.content)
        }
    }

    /**
     * Refresh the active user-data session for this API key. The caller schedules renewal.
     *
     * @return Usage headers after a successful refresh. Treat expiry as a need to reconcile orders.
     */
    public suspend fun keepUserStream(): BinanceResponse<Unit> =
        client.request(Endpoint.KEEP_USER_STREAM).map { }

    /**
     * End the exchange-side listen-key session for this API key. Other consumers sharing that
     * session may also be disconnected. Cancel individual collectors to release only their sockets.
     *
     * @return Usage headers after a successful request.
     */
    public suspend fun closeUserStream(): BinanceResponse<Unit> =
        client.request(Endpoint.CLOSE_USER_STREAM).map { }

    private fun optionalSymbol(symbol: Symbol?): Map<String, String> =
        if (symbol == null) emptyMap() else mapOf("symbol" to symbol.value)

    private fun orderParams(symbol: Symbol, orderId: Long): Map<String, String> {
        require(orderId > 0) { "Order ID must be positive" }
        return mapOf("symbol" to symbol.value, "orderId" to orderId.toString())
    }
}

internal val CLIENT_ORDER_ID = Regex("""[.A-Za-z0-9_:/-]{1,36}""")
internal fun Decimal.isOrderValue(): Boolean =
    text.none { it == '-' || it == 'e' || it == 'E' } && text.any { it in '1'..'9' }
