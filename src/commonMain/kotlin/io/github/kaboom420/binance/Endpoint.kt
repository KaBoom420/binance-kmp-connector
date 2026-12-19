package io.github.kaboom420.binance

import io.github.kaboom420.binance.Authentication.API_KEY
import io.github.kaboom420.binance.Authentication.SIGNED
import io.github.kaboom420.binance.Verb.DELETE
import io.github.kaboom420.binance.Verb.POST
import io.github.kaboom420.binance.Verb.PUT

/** Authentication enforced before a request can leave the client. */
public enum class Authentication {
    /** No credentials are sent, even on a client with configured credentials. */
    PUBLIC,

    /** Attach the API key header without adding an HMAC signature. */
    API_KEY,

    /** Sign the encoded query and send the key header, timestamp and receive window. */
    SIGNED,
}

/** HTTP method selected by the route catalogue. Callers cannot override it. */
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
 * the [coverage guide](https://github.com/KaBoom420/binance-kmp-connector/blob/v0.1.0/docs/coverage.md).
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
    /** Check whether the selected Futures REST service is reachable. See [MarketData.ping]. */
    PING(both("ping")),
    /** Read the exchange clock in epoch milliseconds. See [MarketData.serverTime]. */
    TIME(both("time")),
    /** List contract definitions, trading filters and rate limits. See [MarketData.exchangeInfo]. */
    EXCHANGE_INFO(both("exchangeInfo")),
    /** Snapshot a contract's bids and asks. The optional limit controls weight. See [MarketData.depth]. */
    DEPTH(both("depth"), required = arrayOf("symbol")),
    /** Read USDⓈ-M Retail Price Improvement order book levels for one contract. */
    RPI_DEPTH(usd("rpiDepth"), required = arrayOf("symbol")),
    /** Read recent individual executions. See [MarketData.trades]. */
    RECENT_TRADES(both("trades"), required = arrayOf("symbol")),
    /** Look up older individual trades with an API key. Use a trade ID as the pagination cursor. */
    HISTORICAL_TRADES(both("historicalTrades"), API_KEY, required = arrayOf("symbol")),
    /** Read grouped market executions. The inclusive fromId uses aggregate IDs. See [MarketData.aggregateTrades]. */
    AGGREGATE_TRADES(both("aggTrades"), required = arrayOf("symbol")),
    /** Read contract OHLCV bars for a symbol and interval. See [MarketData.candles]. */
    KLINES(both("klines"), required = arrayOf("symbol", "interval")),
    /** Read candles for a rolling contract series identified by the underlying pair and contract type. */
    CONTINUOUS_KLINES(both("continuousKlines"), required = arrayOf("pair", "contractType", "interval")),
    /** Read candles calculated from the underlying index price of a pair. */
    INDEX_PRICE_KLINES(both("indexPriceKlines"), required = arrayOf("pair", "interval")),
    /** Read candles calculated from the derivatives mark price for one contract. */
    MARK_PRICE_KLINES(both("markPriceKlines"), required = arrayOf("symbol", "interval")),
    /** Read the premium index over time. Values can be negative. */
    PREMIUM_INDEX_KLINES(both("premiumIndexKlines"), required = arrayOf("symbol", "interval")),
    /** Read mark price, index price and available funding fields. See [MarketData.markPrice]. */
    MARK_PRICE(both("premiumIndex")),
    /** Read historical funding settlements. COIN-M requires a symbol. See [MarketData.fundingRates]. */
    FUNDING_RATE(both("fundingRate")),
    /** List contract-specific adjustments to funding intervals, caps and floors. */
    FUNDING_INFO(both("fundingInfo")),
    /** Read rolling 24-hour price statistics. An unfiltered query may carry higher weight. */
    TICKER_24H(both("ticker/24hr")),
    /** Read the latest traded price through the current product route. See [MarketData.price]. */
    TICKER_PRICE(Route("/fapi/v2/ticker/price", "/dapi/v1/ticker/price")),
    /** Read the older USDⓈ-M price ticker route. Prefer [TICKER_PRICE] for new calls. */
    TICKER_PRICE_V1(usd("ticker/price")),
    /** Read best quotes and quantities. See [MarketData.bookTicker]. */
    BOOK_TICKER(both("ticker/bookTicker")),
    /** Query current open interest in the symbol's contract units. See [MarketData.openInterest]. */
    OPEN_INTEREST(both("openInterest"), required = arrayOf("symbol")),
    /** Read the exchanges and weights composing the price index for the underlying symbol. */
    INDEX_CONSTITUENTS(both("constituents"), required = arrayOf("symbol")),
    /** Read USDⓈ-M multi-asset collateral index information. */
    ASSET_INDEX(usd("assetIndex")),
    /** List USDⓈ-M composite indexes, their component symbols and current weights. */
    COMPOSITE_INDEX(usd("indexInfo")),
    /** Read the reported balances of USDⓈ-M insurance funds. */
    INSURANCE_BALANCE(usd("insuranceBalance")),
    /** Query public USDⓈ-M auto-deleveraging risk information by symbol. */
    ADL_RISK(usd("symbolAdlRisk")),
    /** Read exchange trading sessions for USDⓈ-M instruments with scheduled market hours. */
    TRADING_SCHEDULE(usd("tradingSchedule")),

    // The statistics family does not use either REST product prefix.
    /** Read historical open interest by period. COIN-M also uses a contract type. */
    OPEN_INTEREST_HISTORY(stats("openInterestHist"), required = arrayOf("period")),
    /** Read long-to-short position ratios reported for the exchange's top trader cohort. */
    TOP_POSITION_RATIO(stats("topLongShortPositionRatio"), required = arrayOf("period")),
    /** Read long-to-short account counts as a ratio for the top trader cohort. */
    TOP_ACCOUNT_RATIO(stats("topLongShortAccountRatio"), required = arrayOf("period")),
    /** Read long-to-short account ratios across the exchange for the selected period. */
    GLOBAL_ACCOUNT_RATIO(stats("globalLongShortAccountRatio"), required = arrayOf("period")),
    /** Read aggressive buy and sell volume statistics. Wire routes and units differ by product. */
    TAKER_VOLUME(
        Route("/futures/data/takerlongshortRatio", "/futures/data/takerBuySellVol"),
        required = arrayOf("period"),
    ),
    /** Read the difference between the Futures and index prices for the selected contract series. */
    BASIS(stats("basis"), required = arrayOf("pair", "contractType", "period")),
    /** Read USDⓈ-M delivery prices for a pair of quarterly Futures contracts. */
    DELIVERY_PRICE(Route("/futures/data/delivery-price", null), required = arrayOf("pair")),

    // Account and position queries
    /** Read the authenticated Futures account overview through the current product route. See [Account.information]. */
    ACCOUNT(account("account"), SIGNED),
    /** Read the authenticated account's Futures balances. See [Account.balances]. */
    BALANCE(account("balance"), SIGNED),
    /** Read position quantities, entry prices and risk fields. See [Account.positions]. */
    POSITIONS(account("positionRisk"), SIGNED),
    /** Read USDⓈ-M account information using the v2 schema. Prefer [ACCOUNT] for new calls. */
    ACCOUNT_V2(usd("account", 2), SIGNED),
    /** Read USDⓈ-M balances using the v2 schema. Prefer [BALANCE] for new calls. */
    BALANCE_V2(usd("balance", 2), SIGNED),
    /** Read USDⓈ-M position risk using the v2 schema. Prefer [POSITIONS] for new calls. */
    POSITIONS_V2(usd("positionRisk", 2), SIGNED),
    /** Read USDⓈ-M account-level configuration and permissions. */
    ACCOUNT_CONFIG(usd("accountConfig"), SIGNED),
    /** Read symbol-specific margin and leverage configuration for the USDⓈ-M account. */
    SYMBOL_CONFIG(usd("symbolConfig"), SIGNED),
    /** Read portfolio-margin account information for an eligible asset. */
    PORTFOLIO_MARGIN_ACCOUNT(usd("pmAccountInfo"), SIGNED, required = arrayOf("asset")),
    /** Check the account's one-way or hedge position mode. */
    POSITION_MODE(both("positionSide/dual"), SIGNED),
    /** Check whether USDⓈ-M multi-assets mode is enabled. */
    MULTI_ASSETS_MODE(usd("multiAssetsMargin"), SIGNED),
    /** List changes to isolated margin for a particular symbol. */
    POSITION_MARGIN_HISTORY(both("positionMargin/history"), SIGNED, required = arrayOf("symbol")),
    /** Read notional and leverage brackets for symbols under the current account. */
    LEVERAGE_BRACKETS(Route("/fapi/v1/leverageBracket", "/dapi/v2/leverageBracket"), SIGNED),
    /** Read inverse leverage and notional brackets grouped by COIN-M pair. */
    PAIR_LEVERAGE_BRACKETS(Route(null, "/dapi/v1/leverageBracket"), SIGNED),
    /** Read the authenticated account's maker and taker rates for a contract. */
    COMMISSION_RATE(both("commissionRate"), SIGNED, required = arrayOf("symbol")),
    /** Query the account income ledger, including fees, funding and realized profit entries. */
    INCOME(both("income"), SIGNED),
    /** Query personal executions. Unlike [RECENT_TRADES], these are account-specific fills. */
    USER_TRADES(both("userTrades"), SIGNED),
    /** List forced orders on the current account, including liquidation and auto-deleveraging events. */
    FORCE_ORDERS(both("forceOrders"), SIGNED),
    /** Read the position's estimated auto-deleveraging queue quantile. */
    ADL_QUANTILE(both("adlQuantile"), SIGNED),
    /** Read USDⓈ-M quantitative rule indicators and current trading restrictions. */
    TRADING_STATUS(usd("apiTradingStatus"), SIGNED),
    /** Read the account's USDⓈ-M order rate limits and recent usage. */
    ORDER_RATE_LIMIT(usd("rateLimit/order"), SIGNED),
    /** Read whether the USDⓈ-M account pays eligible fees in BNB. */
    FEE_BURN(usd("feeBurn"), SIGNED),

    // Order queries, including the separate conditional-order service
    /** Query one order by symbol and exchange ID or original client ID. Use this to reconcile uncertain results. */
    ORDER(both("order"), SIGNED, required = arrayOf("symbol")),
    /** Query a single regular order that is still open. A filled order may no longer be returned. */
    OPEN_ORDER(both("openOrder"), SIGNED, required = arrayOf("symbol")),
    /** List open regular orders. Supplying a symbol can reduce request weight. */
    OPEN_ORDERS(both("openOrders"), SIGNED),
    /** Query regular order history, including orders that are no longer open. */
    ALL_ORDERS(both("allOrders"), SIGNED),
    /** Read historical modifications to regular orders for a symbol. */
    AMENDMENT_HISTORY(both("orderAmendment"), SIGNED, required = arrayOf("symbol")),
    /** Query an algorithmic or conditional order by its algorithm ID or client algorithm ID. */
    ALGO_ORDER(both("algoOrder"), SIGNED),
    /** List open algorithmic orders separately from [OPEN_ORDERS]. */
    OPEN_ALGO_ORDERS(both("openAlgoOrders"), SIGNED),
    /** Query algorithmic order history for a particular instrument. */
    ALL_ALGO_ORDERS(both("allAlgoOrders"), SIGNED, required = arrayOf("symbol")),

    // Account changes and order entry. The transport only allows these on demo hosts.
    /** Switch the demo account between one-way and hedge mode. Check existing positions first. */
    CHANGE_POSITION_MODE(both("positionSide/dual"), SIGNED, POST, "dualSidePosition"),
    /** Enable or disable multi-assets mode on the demo USDⓈ-M account. */
    CHANGE_MULTI_ASSETS_MODE(usd("multiAssetsMargin"), SIGNED, POST, "multiAssetsMargin"),
    /** Change initial leverage for one symbol on the demo account. */
    CHANGE_LEVERAGE(both("leverage"), SIGNED, POST, "symbol", "leverage"),
    /** Select isolated or cross margin for a demo symbol. */
    CHANGE_MARGIN_TYPE(both("marginType"), SIGNED, POST, "symbol", "marginType"),
    /** Add or remove isolated margin for a demo position in the specified direction. */
    CHANGE_POSITION_MARGIN(both("positionMargin"), SIGNED, POST, "symbol", "amount", "type"),
    /** Set the USDⓈ-M demo account's BNB fee-payment preference. */
    CHANGE_FEE_BURN(usd("feeBurn"), SIGNED, POST, "feeBurn"),
    /** Submit a regular demo order. Additional fields depend on the order type. */
    NEW_ORDER(both("order"), SIGNED, POST, "symbol", "side", "type"),
    /** Validate a demo USDⓈ-M order through the exchange test route. */
    TEST_ORDER(usd("order/test"), SIGNED, POST, "symbol", "side", "type"),
    /** Amend a demo limit order by exchange ID or original client ID. Queue priority may change. */
    MODIFY_ORDER(both("order"), SIGNED, PUT, "symbol", "side"),
    /** Cancel a single regular demo order, identified by symbol and one order reference. */
    CANCEL_ORDER(both("order"), SIGNED, DELETE, "symbol"),
    /** Submit up to five independent demo orders. Prefer [BatchOrders.place] for typed results. */
    NEW_BATCH(both("batchOrders"), SIGNED, POST, "batchOrders"),
    /** Amend up to five demo limit orders using [BatchOrders.modify] or a raw JSON array. */
    MODIFY_BATCH(both("batchOrders"), SIGNED, PUT, "batchOrders"),
    /** Cancel up to ten demo orders on one symbol. Prefer [BatchOrders.cancel]. */
    CANCEL_BATCH(both("batchOrders"), SIGNED, DELETE, "symbol"),
    /** Cancel all open regular demo orders for one symbol. Algorithmic orders have a separate route. */
    CANCEL_ALL(both("allOpenOrders"), SIGNED, DELETE, "symbol"),
    /** Arm or disarm the exchange's demo countdown cancellation timer. Countdown is in milliseconds. */
    COUNTDOWN_CANCEL_ALL(both("countdownCancelAll"), SIGNED, POST, "symbol", "countdownTime"),
    /** Submit a conditional or algorithmic demo order. Required fields depend on the algorithm and order type. */
    NEW_ALGO_ORDER(both("algoOrder"), SIGNED, POST, "algoType", "symbol", "side", "type"),
    /** Cancel one demo algorithmic order using an algorithm ID or a client algorithm ID. */
    CANCEL_ALGO_ORDER(both("algoOrder"), SIGNED, DELETE),
    /** Cancel all open demo algorithmic orders for one symbol. */
    CANCEL_ALL_ALGO_ORDERS(both("algoOpenOrders"), SIGNED, DELETE, "symbol"),

    // History exports
    /** Request an asynchronous order-history export over a bounded time range. Poll [ORDERS_EXPORT] for its URL. */
    REQUEST_ORDERS_EXPORT(both("order/asyn"), SIGNED, required = arrayOf("startTime", "endTime")),
    /** Request an asynchronous personal trade-history export. Poll [TRADES_EXPORT] for its URL. */
    REQUEST_TRADES_EXPORT(both("trade/asyn"), SIGNED, required = arrayOf("startTime", "endTime")),
    /** Request an asynchronous income-history export. Poll [INCOME_EXPORT] for its URL. */
    REQUEST_INCOME_EXPORT(both("income/asyn"), SIGNED, required = arrayOf("startTime", "endTime")),
    /** Read the status or download URL for a private order-history export. Protect the returned URL. */
    ORDERS_EXPORT(both("order/asyn/id"), SIGNED, required = arrayOf("downloadId")),
    /** Read the status or download URL for a private execution-history export. Protect the returned URL. */
    TRADES_EXPORT(both("trade/asyn/id"), SIGNED, required = arrayOf("downloadId")),
    /** Read the status or download URL for a private income-history export. Protect the returned URL. */
    INCOME_EXPORT(both("income/asyn/id"), SIGNED, required = arrayOf("downloadId")),

    // Convert and user data
    /** List supported USDⓈ-M conversion asset pairs and amount limits. */
    CONVERT_PAIRS(usd("convert/exchangeInfo")),
    /** Request a demo conversion quote by source or destination amount. A quote alone does not accept a conversion. */
    CONVERT_QUOTE(usd("convert/getQuote"), SIGNED, POST, "fromAsset", "toAsset"),
    /** Accept a previously issued conversion quote on a demo account. */
    ACCEPT_QUOTE(usd("convert/acceptQuote"), SIGNED, POST, "quoteId"),
    /** Check a conversion's status by order ID or quote ID. */
    CONVERT_STATUS(usd("convert/orderStatus"), SIGNED),
    /** Start or renew a user-data listen key. See [Account.startUserStream]. */
    START_USER_STREAM(both("listenKey"), API_KEY, POST),
    /** Keep the API key's user-data stream active. See [Account.keepUserStream]. */
    KEEP_USER_STREAM(both("listenKey"), API_KEY, PUT),
    /** Close the user-data session shared by consumers of this API key. See [Account.closeUserStream]. */
    CLOSE_USER_STREAM(both("listenKey"), API_KEY, DELETE);

    /**
     * Resolve the REST path for [product] without any hostname or query string.
     *
     * @return A path beginning with a slash, or null if unsupported on this product.
     */
    public fun path(product: Product): String? = when (product) {
        Product.USD_M -> route.usd
        Product.COIN_M -> route.coin
    }

    /** True for signed non-GET routes. The client refuses these requests in [Environment.PRODUCTION]. */
    public val demoOnly: Boolean get() = authentication == SIGNED && verb != Verb.GET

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
