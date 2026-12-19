package io.github.kaboom420.binance

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Account operations for the client's configured product. Signed requests require a key and
 * signer. Listen-key calls use an API key alone. Callers must protect all response data.
 *
 * Requests use [BinanceClient.request] and share its error and cancellation behavior.
 * The client never creates a private data stream automatically.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#account-information-v3) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/account#account-information)
 */
public class Account internal constructor(private val api: FuturesApi) {
    /**
     * Fetch the signed account summary, including balances and positions.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#account-information-v3) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/account#account-information)
     *
     * @return A product-specific account object as JSON.
     */
    public suspend fun information(): BinanceResponse<JsonElement> =
        api.select(
            usd = { accountInformationV3() },
            coin = { accountInformation() },
        )

    /**
     * Fetch per-asset Futures balances for the authenticated account.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#futures-account-balance-v3) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/account#futures-account-balance)
     *
     * @return Balance entries in the exchange's JSON representation.
     */
    public suspend fun balances(): BinanceResponse<JsonElement> =
        api.select(
            usd = { futuresAccountBalanceV3() },
            coin = { futuresAccountBalance() },
        )

    /**
     * Read position risk data. Use a contract symbol such as BTCUSDT on USDⓈ-M and a pair
     * such as BTCUSD on COIN-M. Omit [symbolOrPair] to include all positions.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#position-information-v3) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#position-information)
     *
     * @return The original position rows. Hedge mode may return multiple rows for one contract.
     */
    public suspend fun positions(symbolOrPair: Symbol? = null): BinanceResponse<JsonElement> =
        api.select(
            usd = { positionInformationV3(symbol = symbolOrPair?.value) },
            coin = { positionInformation(pair = symbolOrPair?.value) },
        )

    /**
     * List open regular orders for [symbol], or across contracts if omitted.
     * A query without a symbol may consume more weight. Conditional orders have separate endpoints.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#current-all-open-orders) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#current-all-open-orders)
     */
    public suspend fun openOrders(symbol: Symbol? = null): BinanceResponse<JsonElement> =
        api.select(
            usd = { currentAllOpenOrders(symbol = symbol?.value) },
            coin = { currentAllOpenOrders(symbol = symbol?.value) },
        )

    /**
     * Query one order to verify its current status after a submission or an interruption.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#query-order) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#query-order)
     *
     * @param symbol Contract that owns the order ID.
     * @param orderId Positive ID assigned by Binance. For client IDs, use the generated `queryOrder` method with `origClientOrderId`.
     * @return Raw order details including its current status and any executed quantity.
     */
    public suspend fun order(symbol: Symbol, orderId: Long): BinanceResponse<JsonElement> =
        api.select(
            usd = { queryOrder(symbol.value, orderId = positive(orderId)) },
            coin = { queryOrder(symbol.value, orderId = positive(orderId)) },
        )

    /**
     * Submit a good-till-canceled demo limit order for a one-way account.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#new-order) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#new-order)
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
        api.requireDemo("newOrder")
        return limitOrder(symbol, side, quantity, price, clientOrderId)
    }

    /**
     * Submit a one-way good-till-canceled order. Live orders require [ProductionPermission.TRADING].
     * Use [demoLimitOrder] when the call site must remain restricted to Demo.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#new-order) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#new-order)
     *
     * @param symbol Contract selected from [MarketData.exchangeInfo].
     * @param side Buy or sell direction.
     * @param quantity Positive fixed-point quantity in symbol units.
     * @param price Positive fixed-point limit price in the quote currency.
     * @param clientOrderId Unique client reference, also used to reconcile an unknown outcome.
     * @return Raw submission response. Verify fills separately through [orderUpdates] or [order].
     */
    public suspend fun limitOrder(
        symbol: Symbol,
        side: Side,
        quantity: Decimal,
        price: Decimal,
        clientOrderId: String,
    ): BinanceResponse<JsonElement> {
        require(CLIENT_ORDER_ID.matches(clientOrderId)) { "Invalid client order ID" }
        require(quantity.isOrderValue() && price.isOrderValue()) { "Expected positive fixed-point order values" }
        return api.select(
            usd = {
                newOrder(
                    symbol = symbol.value, side = side.name, type = "LIMIT", timeInForce = "GTC",
                    quantity = quantity, price = price, newClientOrderId = clientOrderId,
                )
            },
            coin = {
                newOrder(
                    symbol = symbol.value, side = side.name, type = "LIMIT", timeInForce = "GTC",
                    quantity = quantity, price = price, newClientOrderId = clientOrderId,
                )
            },
        )
    }

    /**
     * Cancel a single demo order identified by [symbol] and its positive exchange [orderId].
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#cancel-order) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#cancel-order)
     *
     * @return The server's JSON response. A concurrent fill can race the cancellation.
     * @throws BinanceException.DemoOnly For any production client.
     */
    public suspend fun cancelDemoOrder(symbol: Symbol, orderId: Long): BinanceResponse<JsonElement> {
        api.requireDemo("cancelOrder")
        return cancelOrder(symbol, orderId)
    }

    /**
     * Cancel [orderId] on [symbol]. A fill may race the cancellation. Live cancellations require
     * [ProductionPermission.TRADING]. Use [cancelDemoOrder] to enforce Demo at the call site.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#cancel-order) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#cancel-order)
     */
    public suspend fun cancelOrder(symbol: Symbol, orderId: Long): BinanceResponse<JsonElement> =
        api.select(
            usd = { cancelOrder(symbol.value, orderId = positive(orderId)) },
            coin = { cancelOrder(symbol.value, orderId = positive(orderId)) },
        )

    /**
     * Request a private data session using the configured API key. The server may return an existing key.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/user-data-streams#start-user-data-stream) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/user-data-streams#start-user-data-stream)
     *
     * @return A sensitive [ListenKey] for [FuturesStreams.userData] or [orderUpdates].
     * @see keepUserStream
     * @see closeUserStream
     */
    public suspend fun startUserStream(): BinanceResponse<ListenKey> =
        api.select(
            usd = { startUserDataStream() },
            coin = { startUserDataStream() },
        ).map { raw ->
            decode {
                val key = raw.jsonObject.getValue("listenKey").jsonPrimitive
                require(key.isString)
                ListenKey(key.content)
            }
        }

    /**
     * Refresh the active user-data session for this API key. The caller schedules renewal.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/user-data-streams#keepalive-user-data-stream) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/user-data-streams#keepalive-user-data-stream)
     *
     * @return Usage headers after a successful refresh. Treat expiry as a need to reconcile orders.
     */
    public suspend fun keepUserStream(): BinanceResponse<Unit> =
        api.select(
            usd = { keepaliveUserDataStream() },
            coin = { keepaliveUserDataStream() },
        ).map { }

    /**
     * End the exchange-side listen-key session for this API key. Other consumers sharing that
     * session may also be disconnected. Cancel individual collectors to release only their sockets.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/user-data-streams#close-user-data-stream) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/user-data-streams#close-user-data-stream)
     *
     * @return Usage headers after a successful request.
     */
    public suspend fun closeUserStream(): BinanceResponse<Unit> =
        api.select(
            usd = { closeUserDataStream() },
            coin = { closeUserDataStream() },
        ).map { }

    private fun positive(orderId: Long): Long {
        require(orderId > 0) { "Order ID must be positive" }
        return orderId
    }
}

internal val CLIENT_ORDER_ID = Regex("""[.A-Za-z0-9_:/-]{1,36}""")
internal fun Decimal.isOrderValue(): Boolean =
    text.none { it == '-' || it == 'e' || it == 'E' } && text.any { it in '1'..'9' }
