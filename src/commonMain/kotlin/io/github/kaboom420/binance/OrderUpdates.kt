package io.github.kaboom420.binance

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/**
 * A private `ORDER_TRADE_UPDATE` notification. A single order can produce many updates.
 * [filledQuantity] is cumulative. Summing this value across updates would double-count fills.
 * The execution field describes the event and the status field describes the resulting state.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/user-data-streams) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/user-data-streams)
 *
 * @property symbol Contract to which this order belongs.
 * @property orderId Exchange order ID, unique within a symbol.
 * @property clientOrderId Original client ID or an exchange-generated reference.
 * @property side Buy or sell direction of the order.
 * @property status Latest exchange state, such as `PARTIALLY_FILLED` or `FILLED`.
 * @property execution Event kind, such as `NEW`, `TRADE`, `AMENDMENT` or `CANCELED`.
 * @property eventTime Exchange notification time in epoch milliseconds.
 * @property transactionTime Transaction time in epoch milliseconds from the outer event.
 * @property lastQuantity Quantity of the most recent fill, zero on non-fill events.
 * @property filledQuantity Total executed quantity of the order as of this event.
 * @property lastPrice Execution price of the most recent fill. May be zero when no fill occurred.
 * @property tradeId Individual trade ID for a `TRADE` execution. Null for order lifecycle events.
 * @property commission Fee reported for this event in [commissionAsset], if supplied.
 * @property commissionAsset Asset used to charge the commission, if present.
 * @property realizedProfit Realized profit or loss for this execution if provided. Fees are separate.
 * @property modifyId Modification identifier echoed on an amendment, when supplied by the exchange.
 */
public data class OrderUpdate(
    public val symbol: Symbol,
    public val orderId: Long,
    public val clientOrderId: String,
    public val side: Side,
    public val status: String,
    public val execution: String,
    public val eventTime: Long,
    public val transactionTime: Long,
    public val lastQuantity: Decimal,
    public val filledQuantity: Decimal,
    public val lastPrice: Decimal,
    public val tradeId: Long?,
    public val commission: Decimal?,
    public val commissionAsset: String?,
    public val realizedProfit: Decimal?,
    public val modifyId: Long?,
) {
    /**
     * Check whether this event agrees with [item] by symbol, exchange ID and any echoed client ID.
     * Compare only events from the same account, product and environment. A match does not imply a fill.
     */
    public fun matches(item: BatchItem.Acknowledged): Boolean =
        symbol == item.symbol && orderId == item.orderId && (item.clientOrderId == null || item.clientOrderId == clientOrderId)

    /** Summarize symbol and state without exposing client identifiers, quantities or fees. */
    override fun toString(): String = "OrderUpdate(symbol=$symbol, status=$status, execution=$execution)"
}

/**
 * Collect regular order events from the private user-data stream. Account events and lightweight
 * trade notifications are ignored so that a single execution is not counted twice.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/user-data-streams) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/user-data-streams)
 *
 * @param listenKey Active credential returned by [Account.startUserStream].
 * @return One [OrderUpdate] per full order notification. Keepalive remains the caller's responsibility.
 * @throws BinanceException.ListenKeyExpired When the server announces listen-key expiry.
 * @throws BinanceException.Protocol If a matching event lacks required fields.
 * @see FuturesStreams.userData
 * @sample io.github.kaboom420.binance.readOrderUpdates
 */
public fun FuturesStreams.orderUpdates(listenKey: ListenKey): Flow<OrderUpdate> =
    userData(listenKey).mapNotNull { raw ->
        decode {
            val envelope = raw.jsonObject
            when (envelope.text("e")) {
                "listenKeyExpired" -> throw BinanceException.ListenKeyExpired()
                "ORDER_TRADE_UPDATE" -> envelope.toOrderUpdate()
                else -> null
            }
        }
    }

private fun JsonObject.toOrderUpdate(): OrderUpdate {
    val order = getValue("o").jsonObject
    val execution = order.text("x")
    return OrderUpdate(
        symbol = Symbol(order.text("s")),
        orderId = order.getValue("i").jsonPrimitive.long.also { require(it > 0) },
        clientOrderId = order.text("c"),
        side = Side.valueOf(order.text("S")),
        status = order.text("X"),
        execution = execution,
        eventTime = getValue("E").jsonPrimitive.long,
        transactionTime = getValue("T").jsonPrimitive.long,
        lastQuantity = order.getValue("l").number(),
        filledQuantity = order.getValue("z").number(),
        lastPrice = order.getValue("L").number(),
        tradeId = if (execution == "TRADE") order.getValue("t").jsonPrimitive.long else null,
        commission = order.optional("n")?.let(::Decimal),
        commissionAsset = order.optional("N"),
        realizedProfit = order.optional("rp")?.let(::Decimal),
        modifyId = if (execution == "AMENDMENT") order.optional("M")?.toLong() else null,
    )
}

private fun JsonObject.text(name: String): String = getValue(name).jsonPrimitive.also { require(it.isString) }.content
private fun JsonObject.optional(name: String): String? =
    (get(name) as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }
