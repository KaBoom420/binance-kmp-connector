package io.github.kaboom420.binance

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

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
 * initial snapshot bridge. [FuturesApi.orderBookFlow] implements this sequence check.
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
 * Use [FuturesApi.tradeFeed] for ordered recovery or [FuturesApi.watchOrderBook] for a fresh book after a gap.
 *
 * Malformed messages and unexpected symbols produce [BinanceException.Protocol]. Collect
 * from a shared scope with `shareIn` when several consumers need the same data.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/websocket-market-streams/Connect) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/websocket-market-streams/Connect)
 */
public class FuturesStreams internal constructor(private val api: FuturesApi) {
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
        val base = api.client.config.futuresBase(api.product, "private")
        return api.client.frames("$base/ws/${listenKey.value}")
    }

    /**
     * Subscribe to live aggregate executions for [symbol].
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/market#aggregate-trade-streams) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/ws-streams/~#aggregate-trade-streams)
     *
     * @return Each aggregate as received, without deduplication or backfill. Use [FuturesApi.tradeFeed] to recover gaps.
     */
    public fun aggregateTrades(symbol: Symbol): Flow<AggregateTrade> =
        events(
            api.select(
                usd = { channels.aggregateTradeStreams(symbol.value) },
                coin = { channels.aggregateTradeStreams(symbol.value) },
            ),
        ).map { raw ->
            decode { json.decodeFromJsonElement<AggregateTrade>(raw.forSymbol(symbol)) }
        }

    /**
     * Collect mark and index prices for [symbol] at the requested [speed].
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/market#mark-price-stream) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/ws-streams/~#mark-price-stream)
     *
     * @return Valuation snapshots. Use [FuturesApi.pairMarkPrices] for every active contract of an underlying pair.
     */
    public fun markPrice(symbol: Symbol, speed: PriceSpeed = PriceSpeed.S3): Flow<MarkPriceUpdate> =
        events(markTopic(symbol, speed)).map { it.markPriceUpdate(symbol) }

    /**
     * Follow every best-bid or best-ask update reported for [symbol].
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/public#individual-symbol-book-ticker-streams) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/ws-streams/~#individual-symbol-book-ticker-streams)
     *
     * @return Best prices, quantities, exchange transaction time and update ID.
     */
    public fun bookTicker(symbol: Symbol): Flow<BookTicker> =
        events(
            api.select(
                usd = { channels.individualSymbolBookTickerStreams(symbol.value) },
                coin = { channels.individualSymbolBookTickerStreams(symbol.value) },
            ),
        ).map { raw ->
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
        events(
            api.select(
                usd = { channels.klineCandlestickStreams(symbol.value, interval.wire) },
                coin = { channels.klineCandlestickStreams(symbol.value, interval.wire) },
            ),
        ).map { raw ->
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
     * @see FuturesApi.orderBookFlow
     * @see DepthUpdate
     */
    public fun depth(symbol: Symbol, speed: DepthSpeed = DepthSpeed.MS_250): Flow<DepthUpdate> =
        events(
            api.select(
                usd = { channels.diffBookDepthStreams(symbol.value, speed.wire) },
                coin = { channels.diffBookDepthStreams(symbol.value, speed.wire) },
            ),
        ).map { raw ->
            decode {
                val e = raw.forSymbol(symbol)
                DepthUpdate(
                    symbol, e.long("U"), e.long("u"), e.long("pu"),
                    e.getValue("b").levels(), e.getValue("a").levels(),
                    e.long("E"), e.long("T"),
                )
            }
        }

    private fun events(topic: StreamTopic): Flow<JsonElement> = api.client.singleTopic(topic)

    private fun markTopic(symbol: Symbol, speed: PriceSpeed): StreamTopic = api.select(
        usd = { channels.markPriceStream(symbol.value, speed.wire) },
        coin = { channels.markPriceStream(symbol.value, speed.wire) },
    )

    internal fun pairPrices(pair: Symbol, speed: PriceSpeed): Flow<MarkPriceUpdate> = flow {
        val contracts = api.market.exchangeInfo().data.symbols.filter {
            it.pair == pair.value && (it.contractStatus ?: it.status) == "TRADING"
        }
        require(contracts.isNotEmpty()) { "No active contracts for this pair" }
        val topics = contracts.associateBy { markTopic(it.symbol, speed) }
        marketStream(api.client, topics.keys.toList()).collect { event ->
            emit(event.data.markPriceUpdate(topics.getValue(event.topic).symbol))
        }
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
