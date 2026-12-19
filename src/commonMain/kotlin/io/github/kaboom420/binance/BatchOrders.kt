package io.github.kaboom420.binance

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * Position leg affected by an order. This must agree with the account's position mode.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/common-definition) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/common-definition)
 */
public enum class PositionSide {
    /** Use the single net position in one-way mode. */
    BOTH,

    /** Target the long leg of a hedge-mode account. */
    LONG,

    /** Target the short leg of a hedge-mode account. */
    SHORT,
}

/**
 * Lifetime and matching policy for a typed limit order.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/common-definition) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/common-definition)
 */
public enum class TimeInForce {
    /** Good till canceled. A remaining quantity can rest on the order book. */
    GTC,

    /** Immediate or cancel. Cancel any unfilled remainder after the immediate execution. */
    IOC,

    /** Fill or kill. The entire requested amount must execute immediately. */
    FOK,

    /** Post-only. Prevent an order from immediately taking liquidity. */
    GTX,
}

/**
 * A reference for cancellation or amendment. Pair the identifier with its symbol and account.
 * Use [Exchange] for the Binance ID or [Client] for an original client ID.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#cancel-multiple-orders) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#cancel-multiple-orders)
 */
public sealed interface OrderRef {
    /**
     * References an existing order by its exchange identifier.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#cancel-multiple-orders) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#cancel-multiple-orders)
     *
     * @property id Positive Binance order ID, scoped to the symbol.
     */
    public data class Exchange(public val id: Long) : OrderRef {
        init { require(id > 0) { "Invalid Binance order ID" } }
    }

    /**
     * References an order by the caller's original client order ID.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#cancel-multiple-orders) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#cancel-multiple-orders)
     *
     * @property id One to 36 ASCII letters, digits or characters from `. _ : / -` without spaces.
     */
    public data class Client(public val id: String) : OrderRef {
        init { require(CLIENT_ORDER_ID.matches(id)) { "Invalid client order ID" } }
    }
}

/**
 * A typed input for [BatchOrders.place]. A batch is an ordered list of independent orders.
 * Quantity and price use exchange units and keep their original decimal scale.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#place-multiple-orders) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#place-multiple-orders)
 */
public sealed interface BatchOrder {
    /** Contract on which the order will be placed. */
    public val symbol: Symbol
    /** Direction of this order, independent of the selected hedge leg. */
    public val side: Side
    /** Caller-provided ID used to reconcile this order after an ambiguous response. */
    public val clientOrderId: String
    /** Positive fixed-point order quantity in the symbol's units. */
    public val quantity: Decimal
    /** Position leg configured for the account mode. */
    public val positionSide: PositionSide
    /** If true, forbid an increase in exposure. Only valid in one-way mode. */
    public val reduceOnly: Boolean

    /**
     * A order with a price constraint. The exchange may fill, rest or reject it according to
     * [timeInForce] and available liquidity.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#place-multiple-orders) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#place-multiple-orders)
     *
     * @property symbol Contract to trade, as listed in [ExchangeInfo.symbols].
     * @property side Buy or sell direction of the order.
     * @property clientOrderId Reconciliation key chosen by the caller, unique within this batch.
     * @property quantity Positive fixed-point quantity in order units. Apply the symbol's lot filter first.
     * @property positionSide Use [PositionSide.BOTH] for one-way mode. Hedge mode requires an explicit leg.
     * @property reduceOnly When true the order can only decrease exposure in one-way mode.
     * @property price Positive fixed-point limit price aligned to the symbol's tick size.
     * @property timeInForce Matching and expiration policy. Defaults to good till canceled.
     */
    public data class Limit(
        override val symbol: Symbol,
        override val side: Side,
        override val clientOrderId: String,
        override val quantity: Decimal,
        public val price: Decimal,
        public val timeInForce: TimeInForce = TimeInForce.GTC,
        override val positionSide: PositionSide = PositionSide.BOTH,
        override val reduceOnly: Boolean = false,
    ) : BatchOrder

    /**
     * A market order specified by quantity. Actual execution prices are unknown at submission.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#place-multiple-orders) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#place-multiple-orders)
     *
     * @property symbol Contract to trade, as listed in [ExchangeInfo.symbols].
     * @property side Buy or sell direction of the order.
     * @property clientOrderId Reconciliation key chosen by the caller, unique within this batch.
     * @property quantity Positive fixed-point quantity in order units. Apply the symbol's lot filter first.
     * @property positionSide Use [PositionSide.BOTH] for one-way mode. Hedge mode requires an explicit leg.
     * @property reduceOnly When true the order can only decrease exposure in one-way mode.
     */
    public data class Market(
        override val symbol: Symbol,
        override val side: Side,
        override val clientOrderId: String,
        override val quantity: Decimal,
        override val positionSide: PositionSide = PositionSide.BOTH,
        override val reduceOnly: Boolean = false,
    ) : BatchOrder
}

/**
 * Replacement terms for an existing limit order. Price and quantity are absolute values.
 * A modification may change queue priority. Use [OrderUpdate] for subsequent execution events.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#modify-multiple-orders) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#modify-multiple-orders)
 *
 * @property symbol Symbol of the original order.
 * @property reference Exchange ID or original client ID to amend.
 * @property side Original order side.
 * @property quantity New positive fixed-point order quantity.
 * @property price New positive fixed-point limit price.
 * @property modifyId Optional caller-supplied identifier for matching amendment updates.
 */
public data class Amendment(
    public val symbol: Symbol,
    public val reference: OrderRef,
    public val side: Side,
    public val quantity: Decimal,
    public val price: Decimal,
    /** Optional caller correlation value echoed by Binance when supported. */
    public val modifyId: Long? = null,
)

/**
 * Result at the [index] of one input order. Match definitive acknowledgments against [OrderUpdate].
 * If an outcome is [Unconfirmed], query the exchange before deciding what to do next.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#place-multiple-orders) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#place-multiple-orders)
 */
public sealed interface BatchItem {
    /** Zero-based index in the caller's original input list. */
    public val index: Int

    /**
     * A valid order response with matching identifiers. Acceptance alone says nothing about fill quantity.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#place-multiple-orders) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#place-multiple-orders)
     *
     * @property index Zero-based request index.
     * @property symbol Contract that matched the request.
     * @property orderId Exchange-assigned order ID.
     * @property clientOrderId Echoed client order ID if present in the response.
     * @property status Order state at response time. A later update may supersede it.
     * @property raw Original order object for additional fields. Treat it as sensitive account data.
     */
    public data class Acknowledged(
        override val index: Int,
        public val symbol: Symbol,
        public val orderId: Long,
        public val clientOrderId: String?,
        public val status: String?,
        public val raw: JsonObject,
    ) : BatchItem {
        /** Returns index, contract and status without account identifiers or the raw order. */
        override fun toString(): String = "Acknowledged(index=$index, symbol=$symbol, status=$status)"
    }

    /**
     * The exchange returned a definitive per-item error. Other items can still be accepted.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/error-code) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/error-code)
     *
     * @property index Zero-based input position of the failed item.
     * @property code Negative Binance error code.
     * @property message Exchange-provided description when present. It may echo input values.
     */
    public class Rejected internal constructor(
        override val index: Int,
        public val code: Int,
        public val message: String?,
    ) : BatchItem

    /**
     * The response is incomplete, ambiguous or inconsistent with the request. Never replay it blindly.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/error-code) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/error-code)
     *
     * @property index Zero-based index of the unresolved input item.
     * @property code Exchange code if an explicit unknown-execution status was returned.
     */
    public data class Unconfirmed(override val index: Int, public val code: Int? = null) : BatchItem
}

/**
 * Outcomes in the original input order. The server may execute the items in any order.
 * When response length differs from request length, all indices are considered unresolved.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#place-multiple-orders) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#place-multiple-orders)
 *
 * @property items Exactly one outcome per input after an HTTP response was decoded.
 */
public class BatchResult internal constructor(public val items: List<BatchItem>) {
    /** True when every input has a matching acknowledgment. This does not imply execution. */
    public val allAcknowledged: Boolean get() = items.all { it is BatchItem.Acknowledged }
    /** True if at least one response cannot be attributed or its outcome is unknown. */
    public val needsReconciliation: Boolean get() = items.any { it is BatchItem.Unconfirmed }
}

/**
 * Futures batch operations. Live batches require [ProductionPermission.TRADING]. One method invocation sends exactly one REST request.
 * No splitting, automatic resubmission or rollback is performed.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#place-multiple-orders) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#place-multiple-orders)
 */
public class BatchOrders internal constructor(private val api: FuturesApi) {
    /**
     * Submit 1–5 limit or market orders as a single signed POST.
     * Never splits a request. Validate tick sizes, quantity increments and account mode at the call site.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#place-multiple-orders) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#place-multiple-orders)
     *
     * @param orders Inputs with distinct client IDs. Order in this list determines [BatchItem.index].
     * @return Per-order outcomes and response counters. Inspect all items even on HTTP 200.
     * @throws IllegalArgumentException For malformed inputs, duplicate IDs or missing credentials.
     * @throws BinanceException.DemoOnly Without trading access on production.
     * @throws BinanceException.Transport On lost responses. Reconcile before resubmitting anything.
     * @sample io.github.kaboom420.binance.submitDemoBatch
     */
    public suspend fun place(orders: List<BatchOrder>): BinanceResponse<BatchResult> {
        require(orders.size in 1..5) { "Expected 1–5 orders" }
        val expected = orders.map { Target(it.symbol, OrderRef.Client(it.clientOrderId)) }
        require(expected.map { it.ref }.distinct().size == expected.size) { "Duplicate client order ID" }
        val body = JsonArray(orders.map { it.payload() })
        return api.select(
            usd = { placeMultipleOrders(body) },
            coin = { placeMultipleOrders(body) },
        ).reconcile(expected)
    }

    /**
     * Amend 1–5 existing limit orders using one signed PUT.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#modify-multiple-orders) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#modify-multiple-orders)
     *
     * @param changes Unique targets identified by symbol and one [OrderRef].
     * @return Ordered outcomes. Each echoed modify ID is checked against the supplied identifier.
     * @throws IllegalArgumentException For duplicates, invalid size, nonpositive terms or missing credentials.
     * @throws BinanceException.DemoOnly Without trading access on production.
     * @sample io.github.kaboom420.binance.amendDemoBatch
     */
    public suspend fun modify(changes: List<Amendment>): BinanceResponse<BatchResult> {
        require(changes.size in 1..5) { "Expected 1–5 amendments" }
        val expected = changes.map { Target(it.symbol, it.reference, it.modifyId) }
        require(expected.distinctBy { it.symbol to it.ref }.size == expected.size) { "Duplicate order reference" }
        val body = JsonArray(changes.map { it.payload() })
        return api.select(
            usd = { modifyMultipleOrders(body) },
            coin = { modifyMultipleOrders(body) },
        ).reconcile(expected)
    }

    /**
     * Request cancellation of 1–10 orders using one signed DELETE.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#cancel-multiple-orders) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#cancel-multiple-orders)
     *
     * @param symbol Contract shared by all cancellation targets.
     * @param orders Distinct references, either all [OrderRef.Exchange] or all [OrderRef.Client].
     * @return One outcome per target. An order may have filled before cancellation was processed.
     * @throws IllegalArgumentException For invalid size, mixed ID types, duplicates or missing credentials.
     * @throws BinanceException.DemoOnly Without trading access on production.
     * @sample io.github.kaboom420.binance.cancelDemoBatch
     */
    public suspend fun cancel(symbol: Symbol, orders: List<OrderRef>): BinanceResponse<BatchResult> {
        require(orders.size in 1..10) { "Expected 1–10 cancellation targets" }
        require(orders.distinct().size == orders.size) { "Duplicate order reference" }
        val exchange = orders.first() is OrderRef.Exchange
        require(orders.all { (it is OrderRef.Exchange) == exchange }) { "Choose one type of order ID" }
        val ids = JsonArray(orders.map {
            when (it) {
                is OrderRef.Exchange -> JsonPrimitive(it.id)
                is OrderRef.Client -> JsonPrimitive(it.id)
            }
        })
        val orderIds = ids.takeIf { exchange }
        val clientIds = ids.takeUnless { exchange }
        return api.select(
            usd = { cancelMultipleOrders(symbol.value, orderIds, clientIds) },
            coin = { cancelMultipleOrders(symbol.value, orderIds, clientIds) },
        ).reconcile(orders.map { Target(symbol, it) })
    }

    private fun BinanceResponse<JsonElement>.reconcile(
        targets: List<Target>,
    ): BinanceResponse<BatchResult> = map { raw ->
        // On a length mismatch, even a plausible per-item error can refer to a different index.
        val rows = (raw as? JsonArray)?.takeIf { it.size == targets.size }
        val items = targets.mapIndexed { index, target ->
            target.result(index, rows?.get(index) as? JsonObject)
        }
        // Two inputs cannot both own the same exchange ID for one symbol.
        val acknowledged = items.filterIsInstance<BatchItem.Acknowledged>()
        val counts = acknowledged.groupingBy { targets[it.index].symbol to it.orderId }.eachCount()
        BatchResult(items.map {
            if (it is BatchItem.Acknowledged && counts[targets[it.index].symbol to it.orderId] != 1) {
                BatchItem.Unconfirmed(it.index)
            } else it
        })
    }
}

private data class Target(val symbol: Symbol, val ref: OrderRef, val modifyId: Long? = null) {
    fun result(index: Int, row: JsonObject?): BatchItem {
        val unknown = BatchItem.Unconfirmed(index)
        if (row == null) return unknown
        val code = (row["code"] as? JsonPrimitive)?.intOrNull
        val id = (row["orderId"] as? JsonPrimitive)?.longOrNull?.takeIf { it > 0 }
        val clientId = (row["clientOrderId"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val returnedSymbol = (row["symbol"] as? JsonPrimitive)?.content
        if ("symbol" in row && returnedSymbol != symbol.value) return unknown
        if (modifyId != null && "modifyId" in row && (row["modifyId"] as? JsonPrimitive)?.longOrNull != modifyId) {
            return unknown
        }
        when (ref) {
            is OrderRef.Exchange -> if ("orderId" in row && id != ref.id) return unknown
            is OrderRef.Client -> if ("clientOrderId" in row && clientId != ref.id) return unknown
        }
        if (code != null && code < 0) {
            // Unknown status or a transport timeout is not a definitive rejection.
            if (code == -1000 || code == -1001 || code == -1006 || code == -1007) {
                return BatchItem.Unconfirmed(index, code)
            }
            return BatchItem.Rejected(index, code, (row["msg"] as? JsonPrimitive)?.takeIf { it.isString }?.content)
        }
        if (returnedSymbol == null || id == null || (ref is OrderRef.Client && clientId == null)) return unknown
        val status = (row["status"] as? JsonPrimitive)?.content
        if (status == "REJECTED" || ("code" in row && code != 200)) return unknown
        return BatchItem.Acknowledged(index, symbol, id, clientId, status, row)
    }
}

private fun BatchOrder.payload(): JsonObject = buildJsonObject {
    require(quantity.isOrderValue()) { "Invalid quantity" }
    require(!reduceOnly || positionSide == PositionSide.BOTH) { "Hedge mode does not accept reduceOnly" }
    put("symbol", symbol.value)
    put("side", side.name)
    put("newClientOrderId", clientOrderId)
    put("quantity", quantity.text)
    if (positionSide != PositionSide.BOTH) put("positionSide", positionSide.name)
    if (reduceOnly) put("reduceOnly", "true")
    when (val order = this@payload) {
        is BatchOrder.Limit -> {
            require(order.price.isOrderValue()) { "Invalid price" }
            put("type", "LIMIT")
            put("price", order.price.text)
            put("timeInForce", order.timeInForce.name)
        }
        is BatchOrder.Market -> put("type", "MARKET")
    }
}

private fun Amendment.payload(): JsonObject = buildJsonObject {
    require(quantity.isOrderValue() && price.isOrderValue()) { "Invalid amendment quantity or price" }
    put("symbol", symbol.value)
    put("side", side.name)
    put("quantity", quantity.text)
    put("price", price.text)
    modifyId?.let { put("modifyId", it) }
    when (val order = reference) {
        is OrderRef.Exchange -> put("orderId", order.id)
        is OrderRef.Client -> put("origClientOrderId", order.id)
    }
}

internal fun validateBatch(verb: Verb, params: JsonObject) {
    require(verb == Verb.POST || verb == Verb.PUT || verb == Verb.DELETE) { "Unexpected batch verb" }
    val cancel = verb == Verb.DELETE
    val values = if (cancel) {
        require(("orderIdList" in params) xor ("origClientOrderIdList" in params)) { "Choose one type of order ID" }
        params["orderIdList"] ?: params.getValue("origClientOrderIdList")
    } else params.getValue("batchOrders")
    val rows = values as? JsonArray
    val max = if (cancel) 10 else 5
    require(rows != null && rows.size in 1..max) { "Expected a JSON array with 1–$max entries" }
    if (!cancel) {
        val ids = mutableSetOf<Pair<String, OrderRef>>()
        for (row in rows) {
            require(row is JsonObject) { "Expected order objects" }
            fun text(name: String) = (row[name] as? JsonPrimitive)?.takeIf { it.isString }?.content
            val symbol = requireNotNull(text("symbol")) { "Missing order symbol" }
            Symbol(symbol)
            require(text("side") == "BUY" || text("side") == "SELL") { "Invalid order side" }
            if (verb == Verb.POST) {
                require(!text("type").isNullOrBlank()) { "Missing order type" }
                if ("newClientOrderId" in row) {
                    val id = OrderRef.Client(requireNotNull(text("newClientOrderId")))
                    require(ids.add(symbol to id)) { "Duplicate client order ID" }
                }
            } else {
                require(("orderId" in row) xor ("origClientOrderId" in row)) { "Choose one order reference" }
                val id = if ("orderId" in row) OrderRef.Exchange(requireNotNull((row["orderId"] as? JsonPrimitive)?.longOrNull))
                else OrderRef.Client(requireNotNull(text("origClientOrderId")))
                require(ids.add(symbol to id)) { "Duplicate amendment target" }
            }
        }
    } else {
        require(rows.distinct().size == rows.size) { "Duplicate order ID" }
        require(rows.all {
            it is JsonPrimitive && if ("orderIdList" in params) {
                !it.isString && (it.longOrNull ?: 0) > 0
            } else it.isString && CLIENT_ORDER_ID.matches(it.content)
        }) { "Invalid cancellation ID" }
    }
}
