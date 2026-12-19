package io.github.kaboom420.binance

import io.github.kaboom420.binance.Authentication.API_KEY
import io.github.kaboom420.binance.Authentication.SIGNED
import io.github.kaboom420.binance.Verb.DELETE
import io.github.kaboom420.binance.Verb.POST
import io.github.kaboom420.binance.Verb.PUT

/**
 * Authentication enforced before a request can leave the client.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/general-info) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/general-info)
 */
public enum class Authentication {
    /** No credentials are sent, even on a client with configured credentials. */
    PUBLIC,

    /** Attach the API key header without adding an HMAC signature. */
    API_KEY,

    /** Sign the encoded query and send the key header, timestamp and receive window. */
    SIGNED,
}

/**
 * HTTP method selected by the route catalogue. Callers cannot override it.
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/general-info) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/general-info)
 */
public enum class Verb {
    /** Retrieve data or request a private history export. */
    GET,

    /** Create a resource or submit a command. */
    POST,

    /** Update a resource, including an active user-data session. */
    PUT,

    /** Cancel orders or end the current user-data session. */
    DELETE,
}

/**
 * Closed REST catalogue for [BinanceFutures.request]. The client owns the product-specific
 * path, method, authentication level and trading boundary. A null result from [path] means
 * the product does not offer that operation through this connector.
 *
 * Parameters use Binance wire names and raw, unescaped string values. For a route matrix see
 * the [coverage guide](https://github.com/KaBoom420/binance-kmp-connector/blob/v0.2.0/docs/coverage.md).
 *
 * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/general-info) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/general-info)
 *
 * @property authentication Credential level required before a request can leave the client.
 * @property verb HTTP method specified by the exchange.
 */
public enum class Endpoint(
    private val route: Route,
    public val authentication: Authentication = Authentication.PUBLIC,
    public val verb: Verb = Verb.GET,
    private vararg val required: String,
) {
    // Market data
    /**
     * Check whether the selected Futures REST service is reachable. See [MarketData.ping].
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#test-connectivity) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#test-connectivity)
     */
    PING(both("ping")),
    /**
     * Read the exchange clock in epoch milliseconds. See [MarketData.serverTime].
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#check-server-time) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#check-server-time)
     */
    TIME(both("time")),
    /**
     * List contract definitions, trading filters and rate limits. See [MarketData.exchangeInfo].
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#exchange-information) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#exchange-information)
     */
    EXCHANGE_INFO(both("exchangeInfo")),
    /**
     * Snapshot a contract's bids and asks. The optional limit controls weight. See [MarketData.depth].
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#order-book) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#order-book)
     */
    DEPTH(both("depth"), required = arrayOf("symbol")),
    /**
     * Read USDⓈ-M Retail Price Improvement order book levels for one contract.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#rpi-order-book)
     */
    RPI_DEPTH(usd("rpiDepth"), required = arrayOf("symbol")),
    /**
     * Read recent individual executions. See [MarketData.trades].
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#recent-trades-list) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#recent-trades-list)
     */
    RECENT_TRADES(both("trades"), required = arrayOf("symbol")),
    /**
     * Look up older individual trades with an API key. Use a trade ID as the pagination cursor.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#old-trades-lookup) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#old-trades-lookup)
     */
    HISTORICAL_TRADES(both("historicalTrades"), API_KEY, required = arrayOf("symbol")),
    /**
     * Read grouped market executions. The inclusive fromId uses aggregate IDs. See [MarketData.aggregateTrades].
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#compressed-aggregate-trades-list) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#compressed-aggregate-trades-list)
     */
    AGGREGATE_TRADES(both("aggTrades"), required = arrayOf("symbol")),
    /**
     * Read contract OHLCV bars for a symbol and interval. See [MarketData.candles].
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#kline-candlestick-data) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#kline-candlestick-data)
     */
    KLINES(both("klines"), required = arrayOf("symbol", "interval")),
    /**
     * Read candles for a rolling contract series identified by the underlying pair and contract type.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#continuous-contract-kline-candlestick-data) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#continuous-contract-kline-candlestick-data)
     */
    CONTINUOUS_KLINES(both("continuousKlines"), required = arrayOf("pair", "contractType", "interval")),
    /**
     * Read candles calculated from the underlying index price of a pair.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#index-price-kline-candlestick-data) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#index-price-kline-candlestick-data)
     */
    INDEX_PRICE_KLINES(both("indexPriceKlines"), required = arrayOf("pair", "interval")),
    /**
     * Read candles calculated from the derivatives mark price for one contract.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#mark-price-kline-candlestick-data) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#mark-price-kline-candlestick-data)
     */
    MARK_PRICE_KLINES(both("markPriceKlines"), required = arrayOf("symbol", "interval")),
    /**
     * Read the premium index over time. Values can be negative.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#premium-index-kline-data) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#premium-index-kline-data)
     */
    PREMIUM_INDEX_KLINES(both("premiumIndexKlines"), required = arrayOf("symbol", "interval")),
    /**
     * Read mark price, index price and available funding fields. See [MarketData.markPrice].
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#mark-price) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#index-price-and-mark-price)
     */
    MARK_PRICE(both("premiumIndex")),
    /**
     * Read historical funding settlements. COIN-M requires a symbol. See [MarketData.fundingRates].
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#get-funding-rate-history) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#get-funding-rate-history-of-perpetual-futures)
     */
    FUNDING_RATE(both("fundingRate")),
    /**
     * List contract-specific adjustments to funding intervals, caps and floors.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#get-funding-rate-info) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#get-funding-rate-info)
     */
    FUNDING_INFO(both("fundingInfo")),
    /**
     * Read rolling 24-hour price statistics. An unfiltered query may carry higher weight.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#ticker24hr-price-change-statistics) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#ticker24hr-price-change-statistics)
     */
    TICKER_24H(both("ticker/24hr")),
    /**
     * Read the latest traded price through the current product route. See [MarketData.price].
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#symbol-price-ticker-v2) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#symbol-price-ticker)
     */
    TICKER_PRICE(Route("/fapi/v2/ticker/price", "/dapi/v1/ticker/price")),
    /**
     * Read the older USDⓈ-M price ticker route. Prefer [TICKER_PRICE] for new calls.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#symbol-price-ticker)
     */
    TICKER_PRICE_V1(usd("ticker/price")),
    /**
     * Read best quotes and quantities. See [MarketData.bookTicker].
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#symbol-order-book-ticker) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#symbol-order-book-ticker)
     */
    BOOK_TICKER(both("ticker/bookTicker")),
    /**
     * Query current open interest in the symbol's contract units. See [MarketData.openInterest].
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#open-interest) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#open-interest)
     */
    OPEN_INTEREST(both("openInterest"), required = arrayOf("symbol")),
    /**
     * Read the exchanges and weights composing the price index for the underlying symbol.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#query-index-price-constituents) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#query-index-price-constituents)
     */
    INDEX_CONSTITUENTS(both("constituents"), required = arrayOf("symbol")),
    /**
     * Read USDⓈ-M multi-asset collateral index information.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#asset-index)
     */
    ASSET_INDEX(usd("assetIndex")),
    /**
     * List USDⓈ-M composite indexes, their component symbols and current weights.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#composite-index-symbol-information)
     */
    COMPOSITE_INDEX(usd("indexInfo")),
    /**
     * Read the reported balances of USDⓈ-M insurance funds.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#query-insurance-fund-balance-snapshot)
     */
    INSURANCE_BALANCE(usd("insuranceBalance")),
    /**
     * Query public USDⓈ-M auto-deleveraging risk information by symbol.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#adl-risk)
     */
    ADL_RISK(usd("symbolAdlRisk")),
    /**
     * Read exchange trading sessions for USDⓈ-M instruments with scheduled market hours.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#trading-schedule)
     */
    TRADING_SCHEDULE(usd("tradingSchedule")),

    // The statistics family does not use either REST product prefix.
    /**
     * Read historical open interest by period. COIN-M also uses a contract type.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#open-interest-statistics) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#open-interest-statistics)
     */
    OPEN_INTEREST_HISTORY(stats("openInterestHist"), required = arrayOf("period")),
    /**
     * Read long-to-short position ratios reported for the exchange's top trader cohort.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#top-trader-long-short-ratio-positions) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#top-trader-long-short-ratio-positions)
     */
    TOP_POSITION_RATIO(stats("topLongShortPositionRatio"), required = arrayOf("period")),
    /**
     * Read long-to-short account counts as a ratio for the top trader cohort.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#top-trader-long-short-ratio-accounts) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#top-trader-long-short-ratio-accounts)
     */
    TOP_ACCOUNT_RATIO(stats("topLongShortAccountRatio"), required = arrayOf("period")),
    /**
     * Read long-to-short account ratios across the exchange for the selected period.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#long-short-ratio) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#long-short-ratio)
     */
    GLOBAL_ACCOUNT_RATIO(stats("globalLongShortAccountRatio"), required = arrayOf("period")),
    /** Read aggressive buy and sell volume statistics. Wire routes and units differ by product. */
    TAKER_VOLUME(
        Route("/futures/data/takerlongshortRatio", "/futures/data/takerBuySellVol"),
        required = arrayOf("period"),
    ),
    /**
     * Read the difference between the Futures and index prices for the selected contract series.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#basis) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#basis)
     */
    BASIS(stats("basis"), required = arrayOf("pair", "contractType", "period")),
    /**
     * Read USDⓈ-M delivery prices for a pair of quarterly Futures contracts.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#quarterly-contract-settlement-price)
     */
    DELIVERY_PRICE(Route("/futures/data/delivery-price", null), required = arrayOf("pair")),

    // Account and position queries
    /**
     * Read the authenticated Futures account overview through the current product route. See [Account.information].
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#account-information-v3) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/account#account-information)
     */
    ACCOUNT(account("account"), SIGNED),
    /**
     * Read the authenticated account's Futures balances. See [Account.balances].
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#futures-account-balance-v3) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/account#futures-account-balance)
     */
    BALANCE(account("balance"), SIGNED),
    /**
     * Read position quantities, entry prices and risk fields. See [Account.positions].
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#position-information-v3) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#position-information)
     */
    POSITIONS(account("positionRisk"), SIGNED),
    /**
     * Read USDⓈ-M account information using the v2 schema. Prefer [ACCOUNT] for new calls.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#account-information-v2)
     */
    ACCOUNT_V2(usd("account", 2), SIGNED),
    /**
     * Read USDⓈ-M balances using the v2 schema. Prefer [BALANCE] for new calls.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#futures-account-balance-v2)
     */
    BALANCE_V2(usd("balance", 2), SIGNED),
    /**
     * Read USDⓈ-M position risk using the v2 schema. Prefer [POSITIONS] for new calls.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#position-information-v2)
     */
    POSITIONS_V2(usd("positionRisk", 2), SIGNED),
    /**
     * Read USDⓈ-M account-level configuration and permissions.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#futures-account-configuration)
     */
    ACCOUNT_CONFIG(usd("accountConfig"), SIGNED),
    /**
     * Read symbol-specific margin and leverage configuration for the USDⓈ-M account.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#symbol-configuration)
     */
    SYMBOL_CONFIG(usd("symbolConfig"), SIGNED),
    /**
     * Read portfolio-margin account information for an eligible asset.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/portfolio-margin-endpoints#classic-portfolio-margin-account-information)
     */
    PORTFOLIO_MARGIN_ACCOUNT(usd("pmAccountInfo"), SIGNED, required = arrayOf("asset")),
    /**
     * Check the account's one-way or hedge position mode.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#get-current-position-mode) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/account#get-current-position-mode)
     */
    POSITION_MODE(both("positionSide/dual"), SIGNED),
    /**
     * Check whether USDⓈ-M multi-assets mode is enabled.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#get-current-multi-assets-mode)
     */
    MULTI_ASSETS_MODE(usd("multiAssetsMargin"), SIGNED),
    /**
     * List changes to isolated margin for a particular symbol.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#get-position-margin-change-history) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#get-position-margin-change-history)
     */
    POSITION_MARGIN_HISTORY(both("positionMargin/history"), SIGNED, required = arrayOf("symbol")),
    /**
     * Read notional and leverage brackets for symbols under the current account.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#notional-and-leverage-brackets) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/account#notional-bracket-for-symbol)
     */
    LEVERAGE_BRACKETS(Route("/fapi/v1/leverageBracket", "/dapi/v2/leverageBracket"), SIGNED),
    /**
     * Read inverse leverage and notional brackets grouped by COIN-M pair.
     *
     * Binance documentation · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/account#notional-bracket-for-pair)
     */
    PAIR_LEVERAGE_BRACKETS(Route(null, "/dapi/v1/leverageBracket"), SIGNED),
    /**
     * Read the authenticated account's maker and taker rates for a contract.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#user-commission-rate) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/account#user-commission-rate)
     */
    COMMISSION_RATE(both("commissionRate"), SIGNED, required = arrayOf("symbol")),
    /**
     * Query the account income ledger, including fees, funding and realized profit entries.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#get-income-history) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/account#get-income-history)
     */
    INCOME(both("income"), SIGNED),
    /**
     * Query personal executions. Unlike [RECENT_TRADES], these are account-specific fills.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#account-trade-list) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#account-trade-list)
     */
    USER_TRADES(both("userTrades"), SIGNED),
    /**
     * List forced orders on the current account, including liquidation and auto-deleveraging events.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#users-force-orders) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#users-force-orders)
     */
    FORCE_ORDERS(both("forceOrders"), SIGNED),
    /**
     * Read the position's estimated auto-deleveraging queue quantile.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#position-adl-quantile-estimation) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#position-adl-quantile-estimation)
     */
    ADL_QUANTILE(both("adlQuantile"), SIGNED),
    /**
     * Read USDⓈ-M quantitative rule indicators and current trading restrictions.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#futures-trading-quantitative-rules-indicators)
     */
    TRADING_STATUS(usd("apiTradingStatus"), SIGNED),
    /**
     * Read the account's USDⓈ-M order rate limits and recent usage.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#query-user-rate-limit)
     */
    ORDER_RATE_LIMIT(usd("rateLimit/order"), SIGNED),
    /**
     * Read whether the USDⓈ-M account pays eligible fees in BNB.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#get-bnb-burn-status)
     */
    FEE_BURN(usd("feeBurn"), SIGNED),

    // Order queries, including the separate conditional-order service
    /**
     * Query one order by symbol and exchange ID or original client ID. Use this to reconcile uncertain results.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#query-order) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#query-order)
     */
    ORDER(both("order"), SIGNED, required = arrayOf("symbol")),
    /**
     * Query a single regular order that is still open. A filled order may no longer be returned.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#query-current-open-order) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#query-current-open-order)
     */
    OPEN_ORDER(both("openOrder"), SIGNED, required = arrayOf("symbol")),
    /**
     * List open regular orders. Supplying a symbol can reduce request weight.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#current-all-open-orders) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#current-all-open-orders)
     */
    OPEN_ORDERS(both("openOrders"), SIGNED),
    /**
     * Query regular order history, including orders that are no longer open.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#all-orders) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#all-orders)
     */
    ALL_ORDERS(both("allOrders"), SIGNED),
    /**
     * Read historical modifications to regular orders for a symbol.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#get-order-modify-history) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#get-order-modify-history)
     */
    AMENDMENT_HISTORY(both("orderAmendment"), SIGNED, required = arrayOf("symbol")),
    /**
     * Query an algorithmic or conditional order by its algorithm ID or client algorithm ID.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#query-algo-order) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#query-algo-order)
     */
    ALGO_ORDER(both("algoOrder"), SIGNED),
    /**
     * List open algorithmic orders separately from [OPEN_ORDERS].
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#current-all-algo-open-orders) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#current-all-algo-open-orders)
     */
    OPEN_ALGO_ORDERS(both("openAlgoOrders"), SIGNED),
    /**
     * Query algorithmic order history for a particular instrument.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#query-all-algo-orders) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#query-all-algo-orders)
     */
    ALL_ALGO_ORDERS(both("allAlgoOrders"), SIGNED, required = arrayOf("symbol")),

    // Account changes and order entry. Each requires explicit access on production.
    /**
     * Switch the account between one-way and hedge mode. Check existing positions first.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#change-position-mode) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#change-position-mode)
     */
    CHANGE_POSITION_MODE(both("positionSide/dual"), SIGNED, POST, "dualSidePosition"),
    /**
     * Enable or disable multi-assets mode on the USDⓈ-M account.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#change-multi-assets-mode)
     */
    CHANGE_MULTI_ASSETS_MODE(usd("multiAssetsMargin"), SIGNED, POST, "multiAssetsMargin"),
    /**
     * Change initial leverage for one symbol on the account.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#change-initial-leverage) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#change-initial-leverage)
     */
    CHANGE_LEVERAGE(both("leverage"), SIGNED, POST, "symbol", "leverage"),
    /**
     * Select isolated or cross margin for a symbol.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#change-margin-type) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#change-margin-type)
     */
    CHANGE_MARGIN_TYPE(both("marginType"), SIGNED, POST, "symbol", "marginType"),
    /**
     * Add or remove isolated margin for a position in the specified direction.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#modify-isolated-position-margin) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#modify-isolated-position-margin)
     */
    CHANGE_POSITION_MARGIN(both("positionMargin"), SIGNED, POST, "symbol", "amount", "type"),
    /**
     * Set the USDⓈ-M account's BNB fee-payment preference.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#toggle-bnb-burn-on-futures-trade)
     */
    CHANGE_FEE_BURN(usd("feeBurn"), SIGNED, POST, "feeBurn"),
    /**
     * Submit a regular order. Additional fields depend on the order type.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#new-order) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#new-order)
     */
    NEW_ORDER(both("order"), SIGNED, POST, "symbol", "side", "type"),
    /**
     * Validate a USDⓈ-M order through the exchange test route.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#test-order)
     */
    TEST_ORDER(usd("order/test"), SIGNED, POST, "symbol", "side", "type"),
    /**
     * Amend a limit order by exchange ID or original client ID. Queue priority may change.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#modify-order) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#modify-order)
     */
    MODIFY_ORDER(both("order"), SIGNED, PUT, "symbol", "side"),
    /**
     * Cancel a single regular order, identified by symbol and one order reference.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#cancel-order) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#cancel-order)
     */
    CANCEL_ORDER(both("order"), SIGNED, DELETE, "symbol"),
    /**
     * Submit up to five independent orders. Prefer [BatchOrders.place] for typed results.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#place-multiple-orders) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#place-multiple-orders)
     */
    NEW_BATCH(both("batchOrders"), SIGNED, POST, "batchOrders"),
    /**
     * Amend up to five limit orders using [BatchOrders.modify] or a raw JSON array.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#modify-multiple-orders) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#modify-multiple-orders)
     */
    MODIFY_BATCH(both("batchOrders"), SIGNED, PUT, "batchOrders"),
    /**
     * Cancel up to ten orders on one symbol. Prefer [BatchOrders.cancel].
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#cancel-multiple-orders) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#cancel-multiple-orders)
     */
    CANCEL_BATCH(both("batchOrders"), SIGNED, DELETE, "symbol"),
    /**
     * Cancel all open regular orders for one symbol. Algorithmic orders have a separate route.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#cancel-all-open-orders) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#cancel-all-open-orders)
     */
    CANCEL_ALL(both("allOpenOrders"), SIGNED, DELETE, "symbol"),
    /**
     * Arm or disarm the exchange's countdown cancellation timer. Countdown is in milliseconds.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#auto-cancel-all-open-orders) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#auto-cancel-all-open-orders)
     */
    COUNTDOWN_CANCEL_ALL(both("countdownCancelAll"), SIGNED, POST, "symbol", "countdownTime"),
    /**
     * Submit a conditional or algorithmic order. Required fields depend on the algorithm and order type.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#new-algo-order) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#new-algo-order)
     */
    NEW_ALGO_ORDER(both("algoOrder"), SIGNED, POST, "algoType", "symbol", "side", "type"),
    /**
     * Cancel one algorithmic order using an algorithm ID or a client algorithm ID.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#cancel-algo-order) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#cancel-algo-order)
     */
    CANCEL_ALGO_ORDER(both("algoOrder"), SIGNED, DELETE),
    /**
     * Cancel all open algorithmic orders for one symbol.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#cancel-all-algo-open-orders) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#cancel-all-algo-open-orders)
     */
    CANCEL_ALL_ALGO_ORDERS(both("algoOpenOrders"), SIGNED, DELETE, "symbol"),

    // History exports
    /**
     * Request an asynchronous order-history export over a bounded time range. Poll [ORDERS_EXPORT] for its URL.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#get-download-id-for-futures-order-history) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/account#get-download-id-for-futures-order-history)
     */
    REQUEST_ORDERS_EXPORT(both("order/asyn"), SIGNED, required = arrayOf("startTime", "endTime")),
    /**
     * Request an asynchronous personal trade-history export. Poll [TRADES_EXPORT] for its URL.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#get-download-id-for-futures-trade-history) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/account#get-download-id-for-futures-trade-history)
     */
    REQUEST_TRADES_EXPORT(both("trade/asyn"), SIGNED, required = arrayOf("startTime", "endTime")),
    /**
     * Request an asynchronous income-history export. Poll [INCOME_EXPORT] for its URL.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#get-download-id-for-futures-transaction-history) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/account#get-download-id-for-futures-transaction-history)
     */
    REQUEST_INCOME_EXPORT(both("income/asyn"), SIGNED, required = arrayOf("startTime", "endTime")),
    /**
     * Read the status or download URL for a private order-history export. Protect the returned URL.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#get-futures-order-history-download-link-by-id) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/account#get-futures-order-history-download-link-by-id)
     */
    ORDERS_EXPORT(both("order/asyn/id"), SIGNED, required = arrayOf("downloadId")),
    /**
     * Read the status or download URL for a private execution-history export. Protect the returned URL.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#get-futures-trade-download-link-by-id) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/account#get-futures-trade-download-link-by-id)
     */
    TRADES_EXPORT(both("trade/asyn/id"), SIGNED, required = arrayOf("downloadId")),
    /**
     * Read the status or download URL for a private income-history export. Protect the returned URL.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#get-futures-transaction-history-download-link-by-id) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/account#get-futures-transaction-history-download-link-by-id)
     */
    INCOME_EXPORT(both("income/asyn/id"), SIGNED, required = arrayOf("downloadId")),

    // Convert and user data
    /**
     * List supported USDⓈ-M conversion asset pairs and amount limits.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/convert#list-all-convert-pairs)
     */
    CONVERT_PAIRS(usd("convert/exchangeInfo")),
    /**
     * Request a conversion quote by source or destination amount. A quote alone does not accept a conversion.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/convert#send-quote-request)
     */
    CONVERT_QUOTE(usd("convert/getQuote"), SIGNED, POST, "fromAsset", "toAsset"),
    /**
     * Accept a previously issued conversion quote on a account.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/convert#accept-the-offered-quote)
     */
    ACCEPT_QUOTE(usd("convert/acceptQuote"), SIGNED, POST, "quoteId"),
    /**
     * Check a conversion's status by order ID or quote ID.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/convert#order-status)
     */
    CONVERT_STATUS(usd("convert/orderStatus"), SIGNED),
    /**
     * Start or renew a user-data listen key. See [Account.startUserStream].
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/user-data-streams#start-user-data-stream) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/user-data-streams#start-user-data-stream)
     */
    START_USER_STREAM(both("listenKey"), API_KEY, POST),
    /**
     * Keep the API key's user-data stream active. See [Account.keepUserStream].
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/user-data-streams#keepalive-user-data-stream) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/user-data-streams#keepalive-user-data-stream)
     */
    KEEP_USER_STREAM(both("listenKey"), API_KEY, PUT),
    /**
     * Close the user-data session shared by consumers of this API key. See [Account.closeUserStream].
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/user-data-streams#close-user-data-stream) · [COIN-M](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/user-data-streams#close-user-data-stream)
     */
    CLOSE_USER_STREAM(both("listenKey"), API_KEY, DELETE);

    /**
     * Resolve the REST path for [product] without any hostname or query string.
     *
     * Binance documentation · [USDⓈ-M](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/general-info) · [COIN-M](https://developers.binance.com/en/docs/products/derivatives-trading-coin-futures/general-info)
     *
     * @return A path beginning with a slash, or null if unsupported on this product.
     */
    public fun path(product: Product): String? = when (product) {
        Product.USD_M -> route.usd
        Product.COIN_M -> route.coin
    }

    /** True when the default configuration permits this route only in [Environment.DEMO]. */
    public val demoOnly: Boolean get() = productionPermission != null

    /** Production permission required for this route, or null for a read or listen-key operation. */
    public val productionPermission: ProductionPermission?
        get() = when (this) {
            CHANGE_POSITION_MODE, CHANGE_MULTI_ASSETS_MODE, CHANGE_LEVERAGE, CHANGE_MARGIN_TYPE,
            CHANGE_POSITION_MARGIN, CHANGE_FEE_BURN -> ProductionPermission.ACCOUNT_SETTINGS
            NEW_ORDER, TEST_ORDER, MODIFY_ORDER, CANCEL_ORDER, NEW_BATCH, MODIFY_BATCH,
            CANCEL_BATCH, CANCEL_ALL, COUNTDOWN_CANCEL_ALL, NEW_ALGO_ORDER, CANCEL_ALGO_ORDER,
            CANCEL_ALL_ALGO_ORDERS, CONVERT_QUOTE, ACCEPT_QUOTE -> ProductionPermission.TRADING
            else -> null
        }

    internal fun validate(product: Product, params: Map<String, String>) {
        fun need(key: String) = require(!params[key].isNullOrBlank()) { "$this requires $key" }
        fun oneOf(first: String, second: String) {
            require(!params[first].isNullOrBlank() || !params[second].isNullOrBlank()) {
                "$this requires $first or $second"
            }
        }
        required.forEach(::need)
        val usd = product == Product.USD_M
        when (this) {
            OPEN_INTEREST_HISTORY, TOP_POSITION_RATIO, TOP_ACCOUNT_RATIO, GLOBAL_ACCOUNT_RATIO, TAKER_VOLUME -> {
                need(if (usd) "symbol" else "pair")
                if (!usd && (this == TAKER_VOLUME || this == OPEN_INTEREST_HISTORY)) need("contractType")
            }
            FUNDING_RATE -> if (!usd) need("symbol")
            USER_TRADES -> if (usd) need("symbol")
            OPEN_ORDER, ORDER, CANCEL_ORDER -> oneOf("orderId", "origClientOrderId")
            MODIFY_ORDER -> {
                oneOf("orderId", "origClientOrderId")
                if (usd) need("quantity")
                oneOf("price", "priceMatch")
            }
            ALGO_ORDER, CANCEL_ALGO_ORDER -> oneOf("algoId", "clientAlgoId")
            CONVERT_STATUS -> oneOf("orderId", "quoteId")
            CONVERT_QUOTE -> oneOf("fromAmount", "toAmount")
            NEW_BATCH, MODIFY_BATCH, CANCEL_BATCH -> validateBatch(this, params)
            else -> Unit
        }
    }
}

private class Route(val usd: String?, val coin: String?)

private fun both(path: String): Route = Route("/fapi/v1/$path", "/dapi/v1/$path")
private fun usd(path: String, version: Int = 1): Route = Route("/fapi/v$version/$path", null)
private fun stats(path: String): Route = Route("/futures/data/$path", "/futures/data/$path")
private fun account(path: String): Route = Route("/fapi/v3/$path", "/dapi/v1/$path")
