package io.github.kaboom420.binance

/**
 * Requested batching interval for depth updates. An omitted suffix selects the 250 ms default.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/public#diff-book-depth-streams) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/ws-streams/~#diff-book-depth-streams)
 */
public enum class DepthSpeed(internal val suffix: String) {
    /** Request updates every 100 milliseconds. */
    MS_100("@100ms"),

    /** Request the default interval of 250 milliseconds. */
    MS_250(""),

    /** Request updates every 500 milliseconds. */
    MS_500("@500ms"),
}

/**
 * Publication frequency for mark and index prices. The default omits the speed suffix.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/market#mark-price-stream) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/ws-streams/~#mark-price-stream)
 */
public enum class PriceSpeed(internal val suffix: String) {
    /** Request one update per second. */
    S1("@1s"),

    /** Request the default three-second interval. */
    S3(""),
}

internal enum class Channel(val path: String) { PUBLIC("/public"), MARKET("/market"), PRIVATE("/private") }

/**
 * Validated name and route of one public market subscription. Pass a stream to
 * [FuturesStreams.events] or combine several with [FuturesStreams.combined]. The factory
 * handles lowercase symbol names while keeping the channel and interval case-sensitive.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/websocket-market-streams/Connect) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/websocket-market-streams/Connect)
 *
 * @property name Wire subscription name, excluding the route and host.
 */
public class Stream private constructor(
    public val name: String,
    private val channel: Channel = Channel.MARKET,
    private val product: Product? = null,
) {
    internal fun route(product: Product): String {
        require(this.product == null || this.product == product) { "Unsupported stream for this product" }
        return if (product == Product.COIN_M) "" else channel.path
    }

    /** Return the public subscription name without a host or URL. */
    override fun toString(): String = name

    /**
     * Factories for supported Futures streams. Product-specific restrictions are checked at subscription time.
     */
    public companion object {
        /**
         * Best bid, ask and quantities for [symbol]. See [FuturesStreams.bookTicker] for typed quotes.
         *
         * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/public#individual-symbol-book-ticker-streams) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/ws-streams/~#individual-symbol-book-ticker-streams)
         */
        public fun bookTicker(symbol: Symbol): Stream = Stream("${symbol.streamName}@bookTicker", Channel.PUBLIC)
        /**
         * All-market best bid and ask updates. The exchange may batch or throttle these updates.
         *
         * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/public#all-book-tickers-stream) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/ws-streams/~#all-book-tickers-stream)
         */
        public fun allBookTickers(): Stream = Stream("!bookTicker", Channel.PUBLIC)
        /**
         * Depth diffs for [symbol] at [speed]. Combine with a snapshot before interpreting book state.
         *
         * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/public#diff-book-depth-streams) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/ws-streams/~#diff-book-depth-streams)
         */
        public fun depth(symbol: Symbol, speed: DepthSpeed = DepthSpeed.MS_250): Stream =
            Stream("${symbol.streamName}@depth${speed.suffix}", Channel.PUBLIC)

        /**
         * Periodic view of the best [levels] bids and asks for [symbol] at [speed].
         *
         * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/public#partial-book-depth-streams) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/ws-streams/~#partial-book-depth-streams)
         *
         * @throws IllegalArgumentException If the requested depth is not 5, 10 or 20.
         */
        public fun partialDepth(
            symbol: Symbol,
            levels: Int,
            speed: DepthSpeed = DepthSpeed.MS_250,
        ): Stream {
            require(levels in setOf(5, 10, 20)) { "Expected 5, 10 or 20 levels" }
            return Stream("${symbol.streamName}@depth$levels${speed.suffix}", Channel.PUBLIC)
        }

        /**
         * USDⓈ-M Retail Price Improvement depth updates for [symbol] at a 500 ms interval.
         *
         * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/public#rpi-diff-book-depth-streams)
         */
        public fun rpiDepth(symbol: Symbol): Stream =
            Stream("${symbol.streamName}@rpiDepth@500ms", Channel.PUBLIC, Product.USD_M)

        /**
         * Grouped market executions for [symbol]. See [FuturesStreams.aggregateTrades] for typed events.
         *
         * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/market#aggregate-trade-streams) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/ws-streams/~#aggregate-trade-streams)
         */
        public fun aggregateTrades(symbol: Symbol): Stream = Stream("${symbol.streamName}@aggTrade")
        /**
         * Live contract candles for [symbol] using the exchange wire name of [interval].
         *
         * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/market#kline-candlestick-streams) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/ws-streams/~#kline-candlestick-streams)
         */
        public fun candles(symbol: Symbol, interval: Interval): Stream = Stream("${symbol.streamName}@kline_${interval.wire}")
        /**
         * Continuous contract candles based on [pair], contract [type] and bar [interval].
         * Use the underlying pair, for example `BTCUSD`, without the delivery suffix.
         *
         * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/market#continuous-contract-kline-candlestick-streams) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/ws-streams/~#continuous-contract-kline-candlestick-streams)
         */
        public fun continuousCandles(pair: Symbol, type: ContractType, interval: Interval): Stream =
            Stream("${pair.streamName}_${type.name.lowercase()}@continuousKline_${interval.wire}")

        /**
         * Mark price, index and available funding information for [symbol] at [speed].
         *
         * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/market#mark-price-stream) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/ws-streams/~#mark-price-stream)
         */
        public fun markPrice(symbol: Symbol, speed: PriceSpeed = PriceSpeed.S3): Stream =
            Stream("${symbol.streamName}@markPrice${speed.suffix}")

        /**
         * USDⓈ-M all-market mark price array at [speed]. Inspect each row's symbol before routing it.
         *
         * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/market#mark-price-stream-for-all-market)
         */
        public fun allMarkPrices(speed: PriceSpeed = PriceSpeed.S3): Stream =
            Stream("!markPrice@arr${speed.suffix}", product = Product.USD_M)

        /**
         * COIN-M underlying index price for [pair] at [speed], for example `BTCUSD`.
         *
         * Binance documentation · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/ws-streams/~#index-price-stream)
         */
        public fun indexPrice(pair: Symbol, speed: PriceSpeed = PriceSpeed.S3): Stream =
            Stream("${pair.streamName}@indexPrice${speed.suffix}", product = Product.COIN_M)

        /**
         * COIN-M index-price candles for the underlying [pair] at [interval].
         *
         * Binance documentation · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/ws-streams/~#index-kline-candlestick-streams)
         */
        public fun indexCandles(pair: Symbol, interval: Interval): Stream =
            Stream("${pair.streamName}@indexPriceKline_${interval.wire}", product = Product.COIN_M)

        /**
         * COIN-M mark-price candles for a specific contract [symbol] at [interval].
         *
         * Binance documentation · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/ws-streams/~#mark-price-kline-candlestick-streams)
         */
        public fun markCandles(symbol: Symbol, interval: Interval): Stream =
            Stream("${symbol.streamName}@markPriceKline_${interval.wire}", product = Product.COIN_M)

        /**
         * Rolling 24-hour price and volume statistics for [symbol].
         *
         * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/market#individual-symbol-ticker-streams) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/ws-streams/~#individual-symbol-ticker-streams)
         */
        public fun ticker(symbol: Symbol): Stream = Stream("${symbol.streamName}@ticker")
        /**
         * All-market array of updated rolling 24-hour ticker statistics.
         *
         * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/market#all-market-tickers-streams) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/ws-streams/~#all-market-tickers-streams)
         */
        public fun allTickers(): Stream = Stream("!ticker@arr")
        /**
         * Compact rolling 24-hour price and volume summary for [symbol].
         *
         * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/market#individual-symbol-mini-ticker-stream) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/ws-streams/~#individual-symbol-mini-ticker-stream)
         */
        public fun miniTicker(symbol: Symbol): Stream = Stream("${symbol.streamName}@miniTicker")
        /**
         * All-market array of changed compact tickers. Unchanged symbols can be absent.
         *
         * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/market#all-market-mini-tickers-stream) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/ws-streams/~#all-market-mini-tickers-stream)
         */
        public fun allMiniTickers(): Stream = Stream("!miniTicker@arr")
        /**
         * Liquidation snapshots for [symbol]. Multiple liquidations can collapse into a single event.
         *
         * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/market#liquidation-order-streams) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/ws-streams/~#market-liquidation-order-streams)
         */
        public fun liquidations(symbol: Symbol): Stream = Stream("${symbol.streamName}@forceOrder")
        /**
         * Market-wide forced-order snapshots. The stream is lossy and can be quiet for long periods.
         *
         * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/market#all-market-liquidation-order-streams) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/ws-streams/~#all-market-liquidation-order-streams)
         */
        public fun allLiquidations(): Stream = Stream("!forceOrder@arr")
        /**
         * USDⓈ-M component and weight updates for a composite index [symbol], such as `BTCDOMUSDT`.
         *
         * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/market#composite-index-symbol-information-streams)
         */
        public fun compositeIndex(symbol: Symbol): Stream =
            Stream("${symbol.streamName}@compositeIndex", product = Product.USD_M)
        /**
         * Exchange notifications about listing, settlement or contract changes. Refresh the catalogue on change.
         *
         * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/market#contract-info-stream) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/ws-streams/~#contract-info-stream)
         */
        public fun contractInfo(): Stream = Stream("!contractInfo")
        /**
         * USDⓈ-M trading session notifications for instruments with restricted trading hours.
         *
         * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/market#trading-session-stream)
         */
        public fun tradingSession(): Stream = Stream("tradingSession", product = Product.USD_M)
        /**
         * USDⓈ-M asset-index updates for multi-asset collateral valuation.
         *
         * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/market#asset-index)
         */
        public fun assetIndexes(): Stream = Stream("!assetIndex@arr", product = Product.USD_M)
    }
}
