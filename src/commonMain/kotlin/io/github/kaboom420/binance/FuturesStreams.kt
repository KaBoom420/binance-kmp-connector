package io.github.kaboom420.binance

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onCompletion
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/**
 * A combined subscription envelope from [FuturesStreams.combined].
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/websocket-market-streams/Connect) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/websocket-market-streams/Connect)
 *
 * @property stream Exact subscription name from [Stream.name]. Use this to route arrays as well as objects.
 * @property data Original JSON event or event array. The outer combined-stream envelope is removed.
 */
public data class StreamEvent(public val stream: String, public val data: JsonElement)

/**
 * Live kline for one contract and interval. The same open time can appear many times.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/market#kline-candlestick-streams) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/ws-streams/~#kline-candlestick-streams)
 *
 * @property symbol Contract matching the subscription.
 * @property eventTime Exchange publication time in epoch milliseconds.
 * @property candle Latest OHLCV values. Repeated updates replace the previous view of this interval.
 * @property closed True only on the final exchange update for this bar.
 */
public data class CandleUpdate(
    public val symbol: Symbol,
    public val eventTime: Long,
    public val candle: Candle,
    public val closed: Boolean,
)

/**
 * A diff for one Futures order book. Each changed level carries an absolute quantity.
 * Zero removes the level. Compare [previousId] with the last applied [finalId] after the
 * initial snapshot bridge. [orderBook] implements this sequence check.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/public#diff-book-depth-streams) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/ws-streams/~#diff-book-depth-streams)
 *
 * @property symbol Contract whose price levels changed.
 * @property firstId First update ID covered by the diff, the Binance `U` field.
 * @property finalId Last update ID covered by this diff, the Binance `u` field.
 * @property previousId Final ID of the previous diff, the Binance `pu` field.
 * @property bids Changed buy levels. A missing price is unchanged.
 * @property asks Changed sell levels. A missing price is unchanged.
 * @property eventTime Exchange publication time in epoch milliseconds.
 * @property transactionTime Matching-engine transaction time in epoch milliseconds.
 */
public data class DepthUpdate(
    public val symbol: Symbol,
    public val firstId: Long,
    public val finalId: Long,
    public val previousId: Long,
    public val bids: List<Level>,
    public val asks: List<Level>,
    public val eventTime: Long,
    public val transactionTime: Long,
)

/**
 * Cold subscriptions. Each collector opens its own WebSocket connection or route group.
 * Cancellation releases the session. A lost connection surfaces as [BinanceException.Transport].
 * Use [tradeFeed] for ordered recovery or [watchOrderBook] for a fresh book after a gap.
 *
 * Malformed messages and unexpected symbols produce [BinanceException.Protocol]. Collect
 * from a shared scope with `shareIn` when several consumers need the same data.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/websocket-market-streams/Connect) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/websocket-market-streams/Connect)
 */
public class FuturesStreams internal constructor(
    private val config: BinanceConfig,
    private val transport: Transport,
    private val ensureOpen: () -> Unit,
) {
    /**
     * Subscribe to one public channel and expose each unwrapped JSON payload.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/websocket-market-streams/Connect) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/websocket-market-streams/Connect)
     *
     * @param stream A [Stream] supported by the current [Product].
     * @return A cold flow of JSON objects or arrays, with no transparent reconnect.
     * @throws IllegalArgumentException If a channel is unavailable for the selected product.
     */
    public fun events(stream: Stream): Flow<JsonElement> {
        val route = stream.route(config.product)
        return frames("${config.socketBase}$route/ws/${stream.name}")
    }

    /**
     * Merge channels while retaining the source [StreamEvent.stream] for each event.
     * A separate connection is created for each required Binance route. Event order is preserved
     * within each connection. Losing any connection cancels the group to avoid silent partial data.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/websocket-market-streams/Connect) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/websocket-market-streams/Connect)
     *
     * @param streams At least one public stream. Duplicates are removed. Each route accepts up to 1,024 names.
     * @return A cold flow of tagged events. Cancel and recollect to change the subscription set.
     * @throws IllegalArgumentException For an empty list, unsupported channel or excessive route size.
     * @sample io.github.kaboom420.binance.readChannels
     */
    public fun combined(vararg streams: Stream): Flow<StreamEvent> {
        require(streams.isNotEmpty()) { "At least one stream is required" }
        val connections = streams.groupBy { it.route(config.product) }.map { (route, group) ->
            val names = group.mapTo(linkedSetOf()) { it.name }
            require(names.size <= 1024) { "Too many streams for a single connection" }
            val url = "${config.socketBase}$route/stream?streams=" + names.joinToString("/")
            frames(url).map { raw ->
                decode {
                    val envelope = raw.jsonObject
                    val name = envelope.getValue("stream").jsonPrimitive.content
                    require(name in names)
                    val data = envelope.getValue("data")
                    require(data !is JsonPrimitive)
                    StreamEvent(name, data)
                }
            }.onCompletion { cause ->
                if (cause == null) throw BinanceException.Transport()
            }
        }
        return connections.merge()
    }

    /**
     * Collect private account, execution and session events as raw JSON objects.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/user-data-streams) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/user-data-streams)
     *
     * @param listenKey A key created for the same product and environment via [Account.startUserStream].
     * @return One private session per collector. Watch for `listenKeyExpired` and schedule renewal yourself.
     * @see orderUpdates
     * @see Account.keepUserStream
     */
    public fun userData(listenKey: ListenKey): Flow<JsonElement> {
        val route = if (config.product == Product.USD_M) Channel.PRIVATE.path else ""
        return frames("${config.socketBase}$route/ws/${listenKey.value}")
    }

    /**
     * Subscribe to live aggregate executions for [symbol].
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/market#aggregate-trade-streams) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/ws-streams/~#aggregate-trade-streams)
     *
     * @return Each aggregate as received, without deduplication or backfill. Use [tradeFeed] to recover gaps.
     */
    public fun aggregateTrades(symbol: Symbol): Flow<AggregateTrade> =
        events(Stream.aggregateTrades(symbol)).map { raw ->
            decode { json.decodeFromJsonElement<AggregateTrade>(raw.forSymbol(symbol)) }
        }

    /**
     * Collect mark and index prices for [symbol] at the requested [speed].
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/market#mark-price-stream) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/ws-streams/~#mark-price-stream)
     *
     * @return Valuation snapshots. Use [pairMarkPrices] for every active contract of an underlying pair.
     */
    public fun markPrice(symbol: Symbol, speed: PriceSpeed = PriceSpeed.S3): Flow<MarkPriceUpdate> =
        events(Stream.markPrice(symbol, speed)).map { it.markPriceUpdate(symbol) }

    /**
     * Follow every best-bid or best-ask update reported for [symbol].
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/public#individual-symbol-book-ticker-streams) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/ws-streams/~#individual-symbol-book-ticker-streams)
     *
     * @return Best prices, quantities, exchange transaction time and update ID.
     */
    public fun bookTicker(symbol: Symbol): Flow<BookTicker> =
        events(Stream.bookTicker(symbol)).map { raw ->
            decode {
                val e = raw.forSymbol(symbol)
                BookTicker(
                    symbol, e.getValue("b").number(), e.getValue("B").number(),
                    e.getValue("a").number(), e.getValue("A").number(),
                    e.long("T"), e.long("u"),
                )
            }
        }

    /**
     * Subscribe to the forming and final candles of [symbol] for [interval].
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/market#kline-candlestick-streams) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/ws-streams/~#kline-candlestick-streams)
     *
     * @return Updates keyed by [Candle.openTime]. Use [CandleUpdate.closed] to select completed bars.
     */
    public fun candles(symbol: Symbol, interval: Interval): Flow<CandleUpdate> =
        events(Stream.candles(symbol, interval)).map { raw ->
            decode {
                val event = raw.forSymbol(symbol)
                val k = event.getValue("k").jsonObject
                require(k.getValue("i").jsonPrimitive.content == interval.wire)
                val candle = Candle(
                    k.long("t"), k.long("T"),
                    k.getValue("o").number(), k.getValue("h").number(),
                    k.getValue("l").number(), k.getValue("c").number(),
                    k.getValue("v").number(), k.getValue("q").number(), k.long("n"),
                    k.getValue("V").number(), k.getValue("Q").number(),
                )
                CandleUpdate(symbol, event.long("E"), candle, k.getValue("x").jsonPrimitive.boolean)
            }
        }

    /**
     * Receive absolute depth changes for [symbol] at the selected [speed].
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/public#diff-book-depth-streams) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/ws-streams/~#diff-book-depth-streams)
     *
     * @return Raw diffs with sequence numbers. Each event alone is insufficient to reconstruct the book.
     * @see orderBook
     * @see DepthUpdate
     */
    public fun depth(symbol: Symbol, speed: DepthSpeed = DepthSpeed.MS_250): Flow<DepthUpdate> =
        events(Stream.depth(symbol, speed)).map { raw ->
            decode {
                val e = raw.forSymbol(symbol)
                DepthUpdate(
                    symbol, e.long("U"), e.long("u"), e.long("pu"),
                    e.getValue("b").levels(), e.getValue("a").levels(),
                    e.long("E"), e.long("T"),
                )
            }
        }

    private fun frames(url: String): Flow<JsonElement> = flow {
        ensureOpen()
        val upstream = flow { emitAll(transport.socket(url)) }.catch { failure ->
            when (failure) {
                is CancellationException, is BinanceException -> throw failure
                is Exception -> throw BinanceException.Transport()
                else -> throw failure
            }
        }.map { text ->
            decode {
                val data = parsePayload(text)
                val code = ((data as? JsonObject)?.get("code") as? JsonPrimitive)?.intOrNull
                if (code != null) throw BinanceException.Protocol(code)
                data
            }
        }
        emitAll(upstream)
    }
}

/**
 * One streaming valuation for a single contract.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/market#mark-price-stream) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/ws-streams/~#mark-price-stream)
 *
 * @property symbol Contract producing the event.
 * @property eventTime Event time in epoch milliseconds.
 * @property markPrice Mark price for this contract.
 * @property indexPrice Underlying price index used for valuation.
 * @property fundingRate Signed decimal fraction when a rate is present. A value of 0.0001 means 0.01%.
 * @property nextFundingTime Next funding time in epoch milliseconds. May be null or zero on a dated contract.
 */
public data class MarkPriceUpdate(
    public val symbol: Symbol,
    public val eventTime: Long,
    public val markPrice: Decimal,
    public val indexPrice: Decimal,
    public val fundingRate: Decimal?,
    public val nextFundingTime: Long?,
)

/**
 * Resolve trading contracts from [MarketData.exchangeInfo] once per collection and subscribe
 * to individual symbol mark prices over one combined socket. Each event identifies its contract.
 * Recollect after a listing or expiry to refresh the instrument list.
 *
 * Binance documentation · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/ws-streams/~#mark-price-of-all-symbols-of-a-pair)
 *
 * @param pair Underlying exchange pair, for example `BTCUSD` for inverse BTC contracts.
 * @param speed Requested price update interval for all selected symbols.
 * @return A flow of individual [MarkPriceUpdate] events in exchange delivery order.
 * @throws IllegalArgumentException On collection when no trading contracts match the pair.
 */
public fun BinanceFutures.pairMarkPrices(
    pair: Symbol,
    speed: PriceSpeed = PriceSpeed.S3,
): Flow<MarkPriceUpdate> = flow {
    val contracts = market.exchangeInfo().data.symbols.filter {
        it.pair == pair.value && (it.contractStatus ?: it.status) == "TRADING"
    }
    require(contracts.isNotEmpty()) { "No active contracts for this pair" }
    val subscriptions = contracts.map { Stream.markPrice(it.symbol, speed) }
    val symbols = contracts.associateBy { Stream.markPrice(it.symbol, speed).name }
    streams.combined(*subscriptions.toTypedArray()).collect { event ->
        emit(event.data.markPriceUpdate(symbols.getValue(event.stream).symbol))
    }
}

private fun JsonElement.markPriceUpdate(symbol: Symbol): MarkPriceUpdate = decode {
    val event = forSymbol(symbol)
    MarkPriceUpdate(
        symbol, event.long("E"), event.getValue("p").number(), event.getValue("i").number(),
        event["r"]?.jsonPrimitive?.content?.takeIf { it.isNotEmpty() }?.let(::Decimal),
        event["T"]?.jsonPrimitive?.long,
    )
}

private fun JsonElement.forSymbol(symbol: Symbol): JsonObject = jsonObject.also {
    require(it.getValue("s").jsonPrimitive.content == symbol.value)
}

private fun JsonObject.long(key: String): Long = getValue(key).jsonPrimitive.long
