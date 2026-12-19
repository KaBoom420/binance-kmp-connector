package io.github.kaboom420.binance

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/**
 * A snapshot of the exchange catalogue for the selected Futures family.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#exchange-information) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#exchange-information)
 *
 * @property serverTime Exchange time in epoch milliseconds when the catalogue was generated.
 * @property symbols Listed contracts, including entries that may be suspended or awaiting settlement.
 */
@Serializable
public data class ExchangeInfo(
    public val serverTime: Long,
    public val symbols: List<Contract>,
)

/**
 * A tradable instrument as described by the exchange. A pair can have several expiries.
 * Check the trading status and applicable filters before constructing a demo order.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#exchange-information) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#exchange-information)
 *
 * @property symbol Unique instrument code, such as `BTCUSD_PERP`.
 * @property pair Underlying pair that groups perpetual and dated contracts, such as `BTCUSD`.
 * @property contractType Exchange contract category. Kept as text to allow new categories.
 * @property baseAsset Asset whose price is quoted for this instrument.
 * @property quoteAsset Currency in which the price is expressed.
 * @property filters Exchange filter objects keyed by their `filterType` field. These include price and lot increments.
 * @property status USDⓈ-M trading state, if returned. Active contracts normally report `TRADING`.
 * @property contractStatus COIN-M trading state, if supplied instead of [status].
 */
@Serializable
public data class Contract(
    public val symbol: Symbol,
    public val pair: String,
    public val contractType: String,
    public val baseAsset: String,
    public val quoteAsset: String,
    public val filters: List<JsonObject>,
    public val status: String? = null,
    public val contractStatus: String? = null,
)

/**
 * Latest contract trade price from [MarketData.price]. This price can differ from [MarkPrice].
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#symbol-price-ticker-v2) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#symbol-price-ticker)
 *
 * @property symbol Contract queried.
 * @property price Last trade price in quote currency per base unit.
 * @property time Exchange transaction time in epoch milliseconds.
 */
@Serializable
public data class Price(
    public val symbol: Symbol,
    public val price: Decimal,
    public val time: Long,
)

/**
 * Best bid and ask from REST or the public book-ticker stream. This is a top-of-book quote.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#symbol-order-book-ticker) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#symbol-order-book-ticker)
 *
 * @property symbol Contract producing this quote.
 * @property bidPrice Highest quoted bid.
 * @property bidQty Quantity available at the best bid, in the contract's order units.
 * @property askPrice Lowest quoted ask.
 * @property askQty Quantity available at the best ask, in the contract's order units.
 * @property time Exchange transaction time in epoch milliseconds.
 * @property lastUpdateId Order-book sequence ID associated with the quote. Updates can skip IDs.
 */
@Serializable
public data class BookTicker(
    public val symbol: Symbol,
    public val bidPrice: Decimal,
    public val bidQty: Decimal,
    public val askPrice: Decimal,
    public val askQty: Decimal,
    public val time: Long,
    public val lastUpdateId: Long,
)

/**
 * A contract valuation and its underlying index from [MarketData.markPrice].
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#mark-price) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#index-price-and-mark-price)
 *
 * @property symbol Contract being valued.
 * @property markPrice Exchange mark price used for risk calculations.
 * @property indexPrice Reference index price of the underlying.
 * @property time Exchange update time in epoch milliseconds.
 * @property nextFundingTime Next funding timestamp in epoch milliseconds. May be null or zero on dated contracts.
 * @property lastFundingRate Last reported funding rate as decimal text. Some contracts use an empty string.
 */
@Serializable
public data class MarkPrice(
    public val symbol: Symbol,
    public val markPrice: Decimal,
    public val indexPrice: Decimal,
    public val time: Long,
    public val nextFundingTime: Long? = null,
    public val lastFundingRate: String? = null,
)

/**
 * One historical funding observation. Rates are fractions, so `0.0001` is 0.01%.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#get-funding-rate-history) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#get-funding-rate-history-of-perpetual-futures)
 *
 * @property symbol Perpetual contract to which the funding applies.
 * @property fundingTime Settlement time in epoch milliseconds.
 * @property fundingRate Signed funding fraction for this settlement interval.
 * @property markPrice Mark price at settlement as returned by the exchange, if included.
 */
@Serializable
public data class FundingRate(
    public val symbol: Symbol,
    public val fundingTime: Long,
    public val fundingRate: Decimal,
    public val markPrice: String? = null,
)

/**
 * Outstanding open positions reported for a single contract.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#open-interest) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#open-interest)
 *
 * @property symbol Contract being measured.
 * @property openInterest Total open interest in the exchange's contract units. No currency conversion is applied.
 * @property time Observation time in epoch milliseconds.
 */
@Serializable
public data class OpenInterest(
    public val symbol: Symbol,
    public val openInterest: Decimal,
    public val time: Long,
)

/**
 * An individual execution from [MarketData.trades]. Compare [AggregateTrade] for grouped executions.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#recent-trades-list) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#recent-trades-list)
 *
 * @property id Trade ID in the symbol's individual trade sequence.
 * @property price Executed price in quote currency per base unit.
 * @property quantity Executed quantity in the symbol's order units.
 * @property time Trade time in epoch milliseconds.
 * @property isBuyerMaker True if the buyer provided liquidity and the taker sold.
 */
@Serializable
public data class Trade(
    public val id: Long,
    public val price: Decimal,
    @SerialName("qty") public val quantity: Decimal,
    public val time: Long,
    public val isBuyerMaker: Boolean,
)

/**
 * One exchange aggregate grouped by price and taker side. Identifiers remain 64-bit on every target.
 * Use [id] for recovery. The inclusive span from [firstTradeId] to [lastTradeId] is a different
 * identifier space and should not be used to infer the number of fills in an aggregate.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#compressed-aggregate-trades-list) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#compressed-aggregate-trades-list)
 *
 * @property id Aggregate trade ID scoped to the current product and symbol.
 * @property price Execution price shared by the fills in this aggregate.
 * @property quantity Aggregated quantity in order units, including any RPI component.
 * @property firstTradeId First individual trade ID reported for this aggregate.
 * @property lastTradeId Last individual trade ID reported for this aggregate.
 * @property tradeTime Exchange trade timestamp in epoch milliseconds.
 * @property isBuyerMaker True if the buyer was the passive counterparty. See [aggressor].
 * @property normalQuantity Optional volume excluding Retail Price Improvement fills.
 * @property eventTime WebSocket publication time in epoch milliseconds, generally absent in REST responses.
 */
@Serializable
public data class AggregateTrade(
    @SerialName("a") public val id: Long,
    @SerialName("p") public val price: Decimal,
    @SerialName("q") public val quantity: Decimal,
    @SerialName("f") public val firstTradeId: Long,
    @SerialName("l") public val lastTradeId: Long,
    @SerialName("T") public val tradeTime: Long,
    @SerialName("m") public val isBuyerMaker: Boolean,
    /** Reported volume excluding RPI fills, when provided by the exchange. */
    @SerialName("nq") public val normalQuantity: Decimal? = null,
    /** Exchange event time on live frames. REST replays usually omit it. */
    @SerialName("E") public val eventTime: Long? = null,
) {
    init {
        require(id >= 0 && firstTradeId >= 0 && lastTradeId >= firstTradeId) { "Invalid trade identifiers" }
    }

    /** The taker sells when the buyer is the maker. */
    public val aggressor: Side get() = if (isBuyerMaker) Side.SELL else Side.BUY
}

/**
 * Price level in a snapshot or a depth update.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#order-book) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#order-book)
 *
 * @property price Price of this level. Compare numerically when sorting levels.
 * @property quantity Absolute resting quantity. Zero in an update removes the level.
 */
public data class Level(public val price: Decimal, public val quantity: Decimal)

/**
 * One view of the order book. A synchronized book keeps only the requested number of known levels.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#order-book) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#order-book)
 *
 * @property lastUpdateId Final exchange update ID represented in both sides.
 * @property bids Bids ordered from highest to lowest price, best bid first.
 * @property asks Asks ordered from lowest to highest price, best ask first.
 * @property eventTime Exchange event generation time in epoch milliseconds if available.
 * @property transactionTime Exchange transaction time in epoch milliseconds if available.
 */
public data class Depth(
    public val lastUpdateId: Long,
    public val bids: List<Level>,
    public val asks: List<Level>,
    public val eventTime: Long?,
    public val transactionTime: Long?,
)

/**
 * REST and live candles use the same coordinates. A live candle remains provisional until
 * [CandleUpdate.closed] is true. Volume units differ between linear and inverse Futures.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#kline-candlestick-data) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#kline-candlestick-data)
 *
 * @property openTime First millisecond of this interval on the exchange clock.
 * @property closeTime Last millisecond of this interval, including on an unfinished candle.
 * @property open First observed trade price in the interval.
 * @property high Highest trade price seen in the interval.
 * @property low Lowest trade price seen in the interval.
 * @property close Latest trade price, final once the candle closes.
 * @property volume Base-asset quantity on USDⓈ-M or number of contracts on COIN-M.
 * @property turnover Quote-asset volume on USDⓈ-M or base-asset volume on COIN-M.
 * @property trades Number of reported executions in the candle.
 * @property takerBuyVolume Buy-side taker volume in the same units as [volume].
 * @property takerBuyTurnover Buy-side taker turnover in the same units as [turnover].
 */
public data class Candle(
    public val openTime: Long,
    public val closeTime: Long,
    public val open: Decimal,
    public val high: Decimal,
    public val low: Decimal,
    public val close: Decimal,
    public val volume: Decimal,
    public val turnover: Decimal,
    public val trades: Long,
    public val takerBuyVolume: Decimal,
    public val takerBuyTurnover: Decimal,
)

internal fun JsonElement.number(): Decimal = Decimal(jsonPrimitive.content)

internal fun JsonElement.levels(): List<Level> = jsonArray.map {
    val row = it.jsonArray
    Level(row[0].number(), row[1].number())
}

internal fun JsonElement.snapshot(): Depth = with(jsonObject) {
    Depth(
        getValue("lastUpdateId").jsonPrimitive.long,
        getValue("bids").levels(),
        getValue("asks").levels(),
        get("E")?.jsonPrimitive?.long,
        get("T")?.jsonPrimitive?.long,
    )
}

internal fun JsonArray.candle(): Candle = Candle(
    openTime = get(0).jsonPrimitive.long,
    closeTime = get(6).jsonPrimitive.long,
    open = get(1).number(),
    high = get(2).number(),
    low = get(3).number(),
    close = get(4).number(),
    volume = get(5).number(),
    turnover = get(7).number(),
    trades = get(8).jsonPrimitive.long,
    takerBuyVolume = get(9).number(),
    takerBuyTurnover = get(10).number(),
)
