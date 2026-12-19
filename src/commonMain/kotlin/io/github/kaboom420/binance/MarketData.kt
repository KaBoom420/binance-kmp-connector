package io.github.kaboom420.binance

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

// These responses normally omit the contract. Never attribute a contradictory echo to the request.
private fun JsonElement.checkSymbolIfPresent(expected: Symbol) {
    val row = jsonObject
    row["symbol"]?.let { require(it.jsonPrimitive.content == expected.value) }
    row["s"]?.let { require(it.jsonPrimitive.content == expected.value) }
}

private inline fun <reified T> JsonElement.tradePage(symbol: Symbol): List<T> =
    jsonArray.map { row ->
        row.checkSymbolIfPresent(symbol)
        json.decodeFromJsonElement<T>(row)
    }

/**
 * Typed market reads. Each call issues one HTTP request and preserves rate-limit headers.
 *
 * A [BinanceException.Api] carries the HTTP status and any Binance error code. Missing or
 * inconsistent fields produce [BinanceException.Protocol]. Network failures surface as
 * [BinanceException.Transport]. Cancellation propagates to the caller.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/general-info) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/general-info)
 *
 * @see Endpoint
 */
public class MarketData internal constructor(private val client: BinanceFutures) {
    private suspend inline fun <T> read(
        endpoint: Endpoint,
        params: Map<String, String> = emptyMap(),
        parse: (JsonElement) -> T,
    ): BinanceResponse<T> = client.request(endpoint, params).map { decode { parse(it) } }

    private suspend inline fun <reified T> single(endpoint: Endpoint, symbol: Symbol): BinanceResponse<T> =
        read(endpoint, symbol.params()) { raw ->
            // COIN-M wraps a symbol-specific ticker in a one-element array.
            val result = if (raw is JsonArray) raw.single() else raw
            require(result.jsonObject.getValue("symbol").jsonPrimitive.content == symbol.value)
            json.decodeFromJsonElement<T>(result)
        }

    /**
     * Check HTTPS reachability for the configured product and environment.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#test-connectivity) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#test-connectivity)
     *
     * @return A Unit response with usage headers when the exchange returns the expected empty object.
     */
    public suspend fun ping(): BinanceResponse<Unit> = read(Endpoint.PING) {
        require(it.jsonObject.isEmpty())
    }

    /**
     * Read the exchange clock. This call leaves [BinanceConfig.clock] unchanged.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#check-server-time) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#check-server-time)
     *
     * @return Server time in Unix epoch milliseconds, useful for diagnosing timestamp errors.
     */
    public suspend fun serverTime(): BinanceResponse<Long> =
        read(Endpoint.TIME) { it.jsonObject.getValue("serverTime").jsonPrimitive.long }

    /**
     * Fetch contract names, trading states and order filters.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#exchange-information) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#exchange-information)
     *
     * @return The current [ExchangeInfo] catalogue. Filter active contracts before choosing a symbol.
     */
    public suspend fun exchangeInfo(): BinanceResponse<ExchangeInfo> =
        read(Endpoint.EXCHANGE_INFO) { json.decodeFromJsonElement<ExchangeInfo>(it) }

    /**
     * Read the most recent trade price for [symbol].
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#symbol-price-ticker-v2) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#symbol-price-ticker)
     *
     * @return One [Price], unwrapping the COIN-M single-symbol array when needed.
     */
    public suspend fun price(symbol: Symbol): BinanceResponse<Price> = single(Endpoint.TICKER_PRICE, symbol)

    /**
     * Fetch the best bid, best ask and available quantities for [symbol].
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#symbol-order-book-ticker) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#symbol-order-book-ticker)
     *
     * @return One quote. To receive changes over time, collect [FuturesStreams.bookTicker].
     * @sample io.github.kaboom420.binance.readQuote
     */
    public suspend fun bookTicker(symbol: Symbol): BinanceResponse<BookTicker> = single(Endpoint.BOOK_TICKER, symbol)

    /**
     * Read mark and index prices for [symbol] together with available funding fields.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#mark-price) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#index-price-and-mark-price)
     *
     * @return Valuation data for one contract. Use [price] for the last execution.
     */
    public suspend fun markPrice(symbol: Symbol): BinanceResponse<MarkPrice> = single(Endpoint.MARK_PRICE, symbol)

    /**
     * Fetch the current open interest for [symbol] in exchange order units.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#open-interest) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#open-interest)
     *
     * @return The reported quantity and observation time.
     */
    public suspend fun openInterest(symbol: Symbol): BinanceResponse<OpenInterest> =
        single(Endpoint.OPEN_INTEREST, symbol)

    /**
     * Request a one-time order book snapshot. Larger limits can consume more request weight.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#order-book) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#order-book)
     *
     * @param symbol Contract whose book should be read.
     * @param limit Maximum levels per side. Allowed values are 5, 10, 20, 50, 100, 500 and 1000.
     * @return Best-first bids and asks with their last update ID.
     * @throws IllegalArgumentException If a depth limit is unsupported.
     * @see orderBook
     */
    public suspend fun depth(symbol: Symbol, limit: Int = 20): BinanceResponse<Depth> {
        require(limit in DEPTH_LIMITS) { "Invalid depth limit" }
        return read(Endpoint.DEPTH, symbol.params(limit)) {
            it.checkSymbolIfPresent(symbol)
            it.snapshot()
        }
    }

    /**
     * Read recent individual executions, preserving trade IDs.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#recent-trades-list) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#recent-trades-list)
     *
     * @param symbol Exact contract name from [exchangeInfo].
     * @param limit Maximum number of executions, from 1 through 1,000.
     * @return Recent trades in the exchange's response order.
     * @throws IllegalArgumentException For an out-of-range limit.
     */
    public suspend fun trades(symbol: Symbol, limit: Int = 100): BinanceResponse<List<Trade>> =
        read(Endpoint.RECENT_TRADES, symbol.params(limit)) { it.tradePage<Trade>(symbol) }

    /**
     * Fetch trades grouped by the exchange at the same price and on the same taker side.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#compressed-aggregate-trades-list) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#compressed-aggregate-trades-list)
     *
     * @param symbol Contract to query. An aggregate ID belongs to one symbol.
     * @param limit Number of aggregates to request, from 1 through 1,000.
     * @param fromId Inclusive aggregate ID, or null for the most recent page.
     * @return One page of [AggregateTrade] records. Resume at the last stored ID plus one.
     * @throws IllegalArgumentException For a negative ID or invalid page size.
     * @see tradeFeed
     */
    public suspend fun aggregateTrades(
        symbol: Symbol,
        limit: Int = 100,
        fromId: Long? = null,
    ): BinanceResponse<List<AggregateTrade>> {
        require(fromId == null || fromId >= 0) { "Invalid aggregate trade ID" }
        val params = symbol.params(limit)
        if (fromId != null) params["fromId"] = fromId.toString()
        return read(Endpoint.AGGREGATE_TRADES, params) { it.tradePage<AggregateTrade>(symbol) }
    }

    /**
     * Load one page of contract OHLCV bars. The final bar may still change.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#kline-candlestick-data) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#kline-candlestick-data)
     *
     * @param symbol Contract whose executions form the bars.
     * @param interval Bar duration. [Interval.MONTH] is a calendar month.
     * @param limit Maximum number of candles, from 1 through 1,500.
     * @param startTime Optional lower time bound in epoch milliseconds.
     * @param endTime Optional upper time bound in epoch milliseconds.
     * @return [Candle] values in the exchange's order. No automatic pagination is performed.
     * @throws IllegalArgumentException For a negative time, reversed range or invalid page size.
     * @sample io.github.kaboom420.binance.closedCandles
     */
    public suspend fun candles(
        symbol: Symbol,
        interval: Interval,
        limit: Int = 100,
        startTime: Long? = null,
        endTime: Long? = null,
    ): BinanceResponse<List<Candle>> {
        val params = symbol.params(limit, max = 1500)
        params["interval"] = interval.wire
        params.addWindow(startTime, endTime)
        return read(Endpoint.KLINES, params) { body -> body.jsonArray.map { it.jsonArray.candle() } }
    }

    /**
     * Fetch historical funding observations, preserving signed rates as decimals.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#get-funding-rate-history) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#get-funding-rate-history-of-perpetual-futures)
     *
     * @param symbol Perpetual contract to query.
     * @param limit Maximum records, from 1 through 1,000.
     * @param startTime Optional lower bound in epoch milliseconds.
     * @param endTime Optional upper bound in epoch milliseconds.
     * @return One page of settlements. Funding intervals can differ across symbols.
     * @throws IllegalArgumentException For a negative time, reversed range or invalid page size.
     */
    public suspend fun fundingRates(
        symbol: Symbol,
        limit: Int = 100,
        startTime: Long? = null,
        endTime: Long? = null,
    ): BinanceResponse<List<FundingRate>> {
        val params = symbol.params(limit)
        params.addWindow(startTime, endTime)
        return read(Endpoint.FUNDING_RATE, params) {
            val page = json.decodeFromJsonElement<List<FundingRate>>(it)
            require(page.all { row -> row.symbol == symbol })
            page
        }
    }
}

private fun Symbol.params(limit: Int? = null, max: Int = 1000): MutableMap<String, String> =
    mutableMapOf("symbol" to value).also {
        if (limit != null) {
            require(limit in 1..max) { "Limit must be in 1..$max" }
            it["limit"] = limit.toString()
        }
    }

private fun MutableMap<String, String>.addWindow(start: Long?, end: Long?) {
    require(start == null || start >= 0) { "Invalid start time" }
    require(end == null || end >= 0) { "Invalid end time" }
    require(start == null || end == null || start <= end) { "Time range reversed" }
    if (start != null) put("startTime", start.toString())
    if (end != null) put("endTime", end.toString())
}
