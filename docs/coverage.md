[Home](../README.md) / Coverage &nbsp; · &nbsp; [WebSockets](streams.md) &nbsp; · &nbsp; [Batch orders](batches.md) &nbsp; · &nbsp; [Testing](testing.md)

# Futures helpers and REST routes

`BinanceFutures` exposes **95 REST operations** through `Endpoint`. For the full set of REST, WebSocket RPC and streaming APIs in `BinanceClient`, see the [38-product catalogue](products.md). An operation can have a different path, version or availability for each product. Counting each supported product separately yields **164 routes**. These tables describe the implemented client, with no promise that an exchange account or a Demo environment has access to every service.

| Access | USDⓈ-M | COIN-M | Tested against Binance |
| --- | ---: | ---: | --- |
| [Public market data](#public-market-data) | 34 | 25 | All 59 routes, credential-free |
| [API key](#api-key) | 4 | 4 | Offline fixtures |
| [Signed reads](#signed-reads) | 36 | 26 | Offline fixtures |
| [Signed changes](#signed-changes) | 20 | 15 | Offline fixtures |
| **Total** | **94** | **70** | **164 route contracts checked locally** |

The reference is the [Binance connector catalogue, December 17, 2026](https://github.com/binance/binance-connector-python/tree/4a34b44f75c38919b5f0e01988727b61146e313b/clients). The 164 routes in this table are a subset of the [REST bindings](products.md). The specialized Futures helpers omit stock-contract agreements. In the general client, agreement operations require a separate production permission. None are invoked automatically.

## Using the catalogue

Prefer the typed `market`, `account` and `batches` helpers when available. For other operations, pass the enum value and raw string parameters to `request`. The result contains the original JSON and rate-limit metadata. The connector selects the authenticated host, path, method and signature, and validates required fields. The exchange remains authoritative for filters, account permissions and allowed parameter combinations.

```kotlin
suspend fun readRawStatistics(client: BinanceFutures) {
    val response = client.request(
        Endpoint.OPEN_INTEREST_HISTORY,
        mapOf("symbol" to "BTCUSDT", "period" to "5m", "limit" to "2"),
    )
    println(response.data)
}
```

The example above is for USDⓈ-M. For COIN-M open interest history, use `pair` and `contractType`. A dash in a path column means that the connector rejects that product and operation combination locally.

[Endpoint source](../src/commonMain/kotlin/io/github/kaboom420/binance/Endpoint.kt) · [Independent test fixture](../src/commonTest/kotlin/io/github/kaboom420/binance/Contracts.kt) · [Market streams](#websocket-subscriptions)

## Public market data

Public queries omit credentials even when the client has a key. The [live catalogue test](../src/jvmTest/kotlin/io/github/kaboom420/binance/PublicRoutesTest.kt) exercises every path in this section.

| Operation | Method | USDⓈ-M | COIN-M |
| --- | --- | --- | --- |
| `PING`<br>Check whether the selected Futures REST service is reachable. See `MarketData.ping`. | GET | `/fapi/v1/ping` | `/dapi/v1/ping` |
| `TIME`<br>Read the exchange clock in epoch milliseconds. See `MarketData.serverTime`. | GET | `/fapi/v1/time` | `/dapi/v1/time` |
| `EXCHANGE_INFO`<br>List contract definitions, trading filters and rate limits. See `MarketData.exchangeInfo`. | GET | `/fapi/v1/exchangeInfo` | `/dapi/v1/exchangeInfo` |
| `DEPTH`<br>Snapshot a contract's bids and asks. The optional limit controls weight. See `MarketData.depth`. | GET | `/fapi/v1/depth` | `/dapi/v1/depth` |
| `RPI_DEPTH`<br>Read USDⓈ-M Retail Price Improvement order book levels for one contract. | GET | `/fapi/v1/rpiDepth` | — |
| `RECENT_TRADES`<br>Read recent individual executions. See `MarketData.trades`. | GET | `/fapi/v1/trades` | `/dapi/v1/trades` |
| `AGGREGATE_TRADES`<br>Read grouped market executions. The inclusive fromId uses aggregate IDs. See `MarketData.aggregateTrades`. | GET | `/fapi/v1/aggTrades` | `/dapi/v1/aggTrades` |
| `KLINES`<br>Read contract OHLCV bars for a symbol and interval. See `MarketData.candles`. | GET | `/fapi/v1/klines` | `/dapi/v1/klines` |
| `CONTINUOUS_KLINES`<br>Read candles for a rolling contract series identified by the underlying pair and contract type. | GET | `/fapi/v1/continuousKlines` | `/dapi/v1/continuousKlines` |
| `INDEX_PRICE_KLINES`<br>Read candles calculated from the underlying index price of a pair. | GET | `/fapi/v1/indexPriceKlines` | `/dapi/v1/indexPriceKlines` |
| `MARK_PRICE_KLINES`<br>Read candles calculated from the derivatives mark price for one contract. | GET | `/fapi/v1/markPriceKlines` | `/dapi/v1/markPriceKlines` |
| `PREMIUM_INDEX_KLINES`<br>Read the premium index over time. Values can be negative. | GET | `/fapi/v1/premiumIndexKlines` | `/dapi/v1/premiumIndexKlines` |
| `MARK_PRICE`<br>Read mark price, index price and available funding fields. See `MarketData.markPrice`. | GET | `/fapi/v1/premiumIndex` | `/dapi/v1/premiumIndex` |
| `FUNDING_RATE`<br>Read historical funding settlements. COIN-M requires a symbol. See `MarketData.fundingRates`. | GET | `/fapi/v1/fundingRate` | `/dapi/v1/fundingRate` |
| `FUNDING_INFO`<br>List contract-specific adjustments to funding intervals, caps and floors. | GET | `/fapi/v1/fundingInfo` | `/dapi/v1/fundingInfo` |
| `TICKER_24H`<br>Read rolling 24-hour price statistics. An unfiltered query may carry higher weight. | GET | `/fapi/v1/ticker/24hr` | `/dapi/v1/ticker/24hr` |
| `TICKER_PRICE`<br>Read the latest traded price through the current product route. See `MarketData.price`. | GET | `/fapi/v2/ticker/price` | `/dapi/v1/ticker/price` |
| `TICKER_PRICE_V1`<br>Read the older USDⓈ-M price ticker route. Prefer `TICKER_PRICE` for new calls. | GET | `/fapi/v1/ticker/price` | — |
| `BOOK_TICKER`<br>Read best quotes and quantities. See `MarketData.bookTicker`. | GET | `/fapi/v1/ticker/bookTicker` | `/dapi/v1/ticker/bookTicker` |
| `OPEN_INTEREST`<br>Query current open interest in the symbol's contract units. See `MarketData.openInterest`. | GET | `/fapi/v1/openInterest` | `/dapi/v1/openInterest` |
| `INDEX_CONSTITUENTS`<br>Read the exchanges and weights composing the price index for the underlying symbol. | GET | `/fapi/v1/constituents` | `/dapi/v1/constituents` |
| `ASSET_INDEX`<br>Read USDⓈ-M multi-asset collateral index information. | GET | `/fapi/v1/assetIndex` | — |
| `COMPOSITE_INDEX`<br>List USDⓈ-M composite indexes, their component symbols and current weights. | GET | `/fapi/v1/indexInfo` | — |
| `INSURANCE_BALANCE`<br>Read the reported balances of USDⓈ-M insurance funds. | GET | `/fapi/v1/insuranceBalance` | — |
| `ADL_RISK`<br>Query public USDⓈ-M auto-deleveraging risk information by symbol. | GET | `/fapi/v1/symbolAdlRisk` | — |
| `TRADING_SCHEDULE`<br>Read exchange trading sessions for USDⓈ-M instruments with scheduled market hours. | GET | `/fapi/v1/tradingSchedule` | — |
| `OPEN_INTEREST_HISTORY`<br>Read historical open interest by period. COIN-M also uses a contract type. | GET | `/futures/data/openInterestHist` | `/futures/data/openInterestHist` |
| `TOP_POSITION_RATIO`<br>Read long-to-short position ratios reported for the exchange's top trader cohort. | GET | `/futures/data/topLongShortPositionRatio` | `/futures/data/topLongShortPositionRatio` |
| `TOP_ACCOUNT_RATIO`<br>Read long-to-short account counts as a ratio for the top trader cohort. | GET | `/futures/data/topLongShortAccountRatio` | `/futures/data/topLongShortAccountRatio` |
| `GLOBAL_ACCOUNT_RATIO`<br>Read long-to-short account ratios across the exchange for the selected period. | GET | `/futures/data/globalLongShortAccountRatio` | `/futures/data/globalLongShortAccountRatio` |
| `TAKER_VOLUME`<br>Read aggressive buy and sell volume statistics. Wire routes and units differ by product. | GET | `/futures/data/takerlongshortRatio` | `/futures/data/takerBuySellVol` |
| `BASIS`<br>Read the difference between the Futures and index prices for the selected contract series. | GET | `/futures/data/basis` | `/futures/data/basis` |
| `DELIVERY_PRICE`<br>Read USDⓈ-M delivery prices for a pair of quarterly Futures contracts. | GET | `/futures/data/delivery-price` | — |
| `CONVERT_PAIRS`<br>List supported USDⓈ-M conversion asset pairs and amount limits. | GET | `/fapi/v1/convert/exchangeInfo` | — |

## API key

These routes send the API key without an HMAC signature. Listen-key management changes the stream session for the selected account. Coordinate renewal and shutdown with other consumers.

| Operation | Method | USDⓈ-M | COIN-M |
| --- | --- | --- | --- |
| `HISTORICAL_TRADES`<br>Look up older individual trades with an API key. Use a trade ID as the pagination cursor. | GET | `/fapi/v1/historicalTrades` | `/dapi/v1/historicalTrades` |
| `START_USER_STREAM`<br>Start or renew a user-data listen key. See `Account.startUserStream`. | POST | `/fapi/v1/listenKey` | `/dapi/v1/listenKey` |
| `KEEP_USER_STREAM`<br>Keep the API key's user-data stream active. See `Account.keepUserStream`. | PUT | `/fapi/v1/listenKey` | `/dapi/v1/listenKey` |
| `CLOSE_USER_STREAM`<br>Close the user-data session shared by consumers of this API key. See `Account.closeUserStream`. | DELETE | `/fapi/v1/listenKey` | `/dapi/v1/listenKey` |

## Signed reads

Use a matching API key and HMAC secret. Account history, export requests, identifiers and response bodies may contain private information. Avoid logging them.

| Operation | Method | USDⓈ-M | COIN-M |
| --- | --- | --- | --- |
| `ACCOUNT`<br>Read the authenticated Futures account overview through the current product route. See `Account.information`. | GET | `/fapi/v3/account` | `/dapi/v1/account` |
| `BALANCE`<br>Read the authenticated account's Futures balances. See `Account.balances`. | GET | `/fapi/v3/balance` | `/dapi/v1/balance` |
| `POSITIONS`<br>Read position quantities, entry prices and risk fields. See `Account.positions`. | GET | `/fapi/v3/positionRisk` | `/dapi/v1/positionRisk` |
| `ACCOUNT_V2`<br>Read USDⓈ-M account information using the v2 schema. Prefer `ACCOUNT` for new calls. | GET | `/fapi/v2/account` | — |
| `BALANCE_V2`<br>Read USDⓈ-M balances using the v2 schema. Prefer `BALANCE` for new calls. | GET | `/fapi/v2/balance` | — |
| `POSITIONS_V2`<br>Read USDⓈ-M position risk using the v2 schema. Prefer `POSITIONS` for new calls. | GET | `/fapi/v2/positionRisk` | — |
| `ACCOUNT_CONFIG`<br>Read USDⓈ-M account-level configuration and permissions. | GET | `/fapi/v1/accountConfig` | — |
| `SYMBOL_CONFIG`<br>Read symbol-specific margin and leverage configuration for the USDⓈ-M account. | GET | `/fapi/v1/symbolConfig` | — |
| `PORTFOLIO_MARGIN_ACCOUNT`<br>Read portfolio-margin account information for an eligible asset. | GET | `/fapi/v1/pmAccountInfo` | — |
| `POSITION_MODE`<br>Check the account's one-way or hedge position mode. | GET | `/fapi/v1/positionSide/dual` | `/dapi/v1/positionSide/dual` |
| `MULTI_ASSETS_MODE`<br>Check whether USDⓈ-M multi-assets mode is enabled. | GET | `/fapi/v1/multiAssetsMargin` | — |
| `POSITION_MARGIN_HISTORY`<br>List changes to isolated margin for a particular symbol. | GET | `/fapi/v1/positionMargin/history` | `/dapi/v1/positionMargin/history` |
| `LEVERAGE_BRACKETS`<br>Read notional and leverage brackets for symbols under the current account. | GET | `/fapi/v1/leverageBracket` | `/dapi/v2/leverageBracket` |
| `PAIR_LEVERAGE_BRACKETS`<br>Read inverse leverage and notional brackets grouped by COIN-M pair. | GET | — | `/dapi/v1/leverageBracket` |
| `COMMISSION_RATE`<br>Read the authenticated account's maker and taker rates for a contract. | GET | `/fapi/v1/commissionRate` | `/dapi/v1/commissionRate` |
| `INCOME`<br>Query the account income ledger, including fees, funding and realized profit entries. | GET | `/fapi/v1/income` | `/dapi/v1/income` |
| `USER_TRADES`<br>Query personal executions. Unlike `RECENT_TRADES`, these are account-specific fills. | GET | `/fapi/v1/userTrades` | `/dapi/v1/userTrades` |
| `FORCE_ORDERS`<br>List forced orders on the current account, including liquidation and auto-deleveraging events. | GET | `/fapi/v1/forceOrders` | `/dapi/v1/forceOrders` |
| `ADL_QUANTILE`<br>Read the position's estimated auto-deleveraging queue quantile. | GET | `/fapi/v1/adlQuantile` | `/dapi/v1/adlQuantile` |
| `TRADING_STATUS`<br>Read USDⓈ-M quantitative rule indicators and current trading restrictions. | GET | `/fapi/v1/apiTradingStatus` | — |
| `ORDER_RATE_LIMIT`<br>Read the account's USDⓈ-M order rate limits and recent usage. | GET | `/fapi/v1/rateLimit/order` | — |
| `FEE_BURN`<br>Read whether the USDⓈ-M account pays eligible fees in BNB. | GET | `/fapi/v1/feeBurn` | — |
| `ORDER`<br>Query one order by symbol and exchange ID or original client ID. Use this to reconcile uncertain results. | GET | `/fapi/v1/order` | `/dapi/v1/order` |
| `OPEN_ORDER`<br>Query a single regular order that is still open. A filled order may no longer be returned. | GET | `/fapi/v1/openOrder` | `/dapi/v1/openOrder` |
| `OPEN_ORDERS`<br>List open regular orders. Supplying a symbol can reduce request weight. | GET | `/fapi/v1/openOrders` | `/dapi/v1/openOrders` |
| `ALL_ORDERS`<br>Query regular order history, including orders that are no longer open. | GET | `/fapi/v1/allOrders` | `/dapi/v1/allOrders` |
| `AMENDMENT_HISTORY`<br>Read historical modifications to regular orders for a symbol. | GET | `/fapi/v1/orderAmendment` | `/dapi/v1/orderAmendment` |
| `ALGO_ORDER`<br>Query an algorithmic or conditional order by its algorithm ID or client algorithm ID. | GET | `/fapi/v1/algoOrder` | `/dapi/v1/algoOrder` |
| `OPEN_ALGO_ORDERS`<br>List open algorithmic orders separately from `OPEN_ORDERS`. | GET | `/fapi/v1/openAlgoOrders` | `/dapi/v1/openAlgoOrders` |
| `ALL_ALGO_ORDERS`<br>Query algorithmic order history for a particular instrument. | GET | `/fapi/v1/allAlgoOrders` | `/dapi/v1/allAlgoOrders` |
| `REQUEST_ORDERS_EXPORT`<br>Request an asynchronous order-history export over a bounded time range. Poll `ORDERS_EXPORT` for its URL. | GET | `/fapi/v1/order/asyn` | `/dapi/v1/order/asyn` |
| `REQUEST_TRADES_EXPORT`<br>Request an asynchronous personal trade-history export. Poll `TRADES_EXPORT` for its URL. | GET | `/fapi/v1/trade/asyn` | `/dapi/v1/trade/asyn` |
| `REQUEST_INCOME_EXPORT`<br>Request an asynchronous income-history export. Poll `INCOME_EXPORT` for its URL. | GET | `/fapi/v1/income/asyn` | `/dapi/v1/income/asyn` |
| `ORDERS_EXPORT`<br>Read the status or download URL for a private order-history export. Protect the returned URL. | GET | `/fapi/v1/order/asyn/id` | `/dapi/v1/order/asyn/id` |
| `TRADES_EXPORT`<br>Read the status or download URL for a private execution-history export. Protect the returned URL. | GET | `/fapi/v1/trade/asyn/id` | `/dapi/v1/trade/asyn/id` |
| `INCOME_EXPORT`<br>Read the status or download URL for a private income-history export. Protect the returned URL. | GET | `/fapi/v1/income/asyn/id` | `/dapi/v1/income/asyn/id` |
| `CONVERT_STATUS`<br>Check a conversion's status by order ID or quote ID. | GET | `/fapi/v1/convert/orderStatus` | — |

## Signed changes

Use matching signing credentials for the selected environment. In production, the six `CHANGE_` operations below require `ACCOUNT_SETTINGS`. Order, batch and conversion operations require `TRADING`. The default policy rejects these changes locally with `BinanceException.DemoOnly`. The [access guide](access.md) explains how to opt in. Never resubmit an order after a timeout without reconciling its original ID.

| Operation | Method | USDⓈ-M | COIN-M |
| --- | --- | --- | --- |
| `CHANGE_POSITION_MODE`<br>Switch the account between one-way and hedge mode. Check existing positions first. | POST | `/fapi/v1/positionSide/dual` | `/dapi/v1/positionSide/dual` |
| `CHANGE_MULTI_ASSETS_MODE`<br>Enable or disable multi-assets mode on the USDⓈ-M account. | POST | `/fapi/v1/multiAssetsMargin` | — |
| `CHANGE_LEVERAGE`<br>Change initial leverage for one symbol on the account. | POST | `/fapi/v1/leverage` | `/dapi/v1/leverage` |
| `CHANGE_MARGIN_TYPE`<br>Select isolated or cross margin for a symbol. | POST | `/fapi/v1/marginType` | `/dapi/v1/marginType` |
| `CHANGE_POSITION_MARGIN`<br>Add or remove isolated margin for a position in the specified direction. | POST | `/fapi/v1/positionMargin` | `/dapi/v1/positionMargin` |
| `CHANGE_FEE_BURN`<br>Set the USDⓈ-M account's BNB fee-payment preference. | POST | `/fapi/v1/feeBurn` | — |
| `NEW_ORDER`<br>Submit a regular order. Additional fields depend on the order type. | POST | `/fapi/v1/order` | `/dapi/v1/order` |
| `TEST_ORDER`<br>Validate a USDⓈ-M order through the exchange test route. | POST | `/fapi/v1/order/test` | — |
| `MODIFY_ORDER`<br>Amend a limit order by exchange ID or original client ID. Queue priority may change. | PUT | `/fapi/v1/order` | `/dapi/v1/order` |
| `CANCEL_ORDER`<br>Cancel a single regular order, identified by symbol and one order reference. | DELETE | `/fapi/v1/order` | `/dapi/v1/order` |
| `NEW_BATCH`<br>Submit up to five independent orders. Prefer `BatchOrders.place` for typed results. | POST | `/fapi/v1/batchOrders` | `/dapi/v1/batchOrders` |
| `MODIFY_BATCH`<br>Amend up to five limit orders using `BatchOrders.modify` or a raw JSON array. | PUT | `/fapi/v1/batchOrders` | `/dapi/v1/batchOrders` |
| `CANCEL_BATCH`<br>Cancel up to ten orders on one symbol. Prefer `BatchOrders.cancel`. | DELETE | `/fapi/v1/batchOrders` | `/dapi/v1/batchOrders` |
| `CANCEL_ALL`<br>Cancel all open regular orders for one symbol. Algorithmic orders have a separate route. | DELETE | `/fapi/v1/allOpenOrders` | `/dapi/v1/allOpenOrders` |
| `COUNTDOWN_CANCEL_ALL`<br>Arm or disarm the exchange's countdown cancellation timer. Countdown is in milliseconds. | POST | `/fapi/v1/countdownCancelAll` | `/dapi/v1/countdownCancelAll` |
| `NEW_ALGO_ORDER`<br>Submit a conditional or algorithmic order. Required fields depend on the algorithm and order type. | POST | `/fapi/v1/algoOrder` | `/dapi/v1/algoOrder` |
| `CANCEL_ALGO_ORDER`<br>Cancel one algorithmic order using an algorithm ID or a client algorithm ID. | DELETE | `/fapi/v1/algoOrder` | `/dapi/v1/algoOrder` |
| `CANCEL_ALL_ALGO_ORDERS`<br>Cancel all open algorithmic orders for one symbol. | DELETE | `/fapi/v1/algoOpenOrders` | `/dapi/v1/algoOpenOrders` |
| `CONVERT_QUOTE`<br>Request a conversion quote by source or destination amount. A quote alone does not accept a conversion. | POST | `/fapi/v1/convert/getQuote` | — |
| `ACCEPT_QUOTE`<br>Accept a previously issued conversion quote on a account. | POST | `/fapi/v1/convert/acceptQuote` | — |

## WebSocket subscriptions

[Stream](../src/commonMain/kotlin/io/github/kaboom420/binance/Stream.kt) has 23 public factories. The [stream guide](streams.md) covers routing, checkpoint recovery and synchronization. Factory names below are relative to `Stream`.

| Family | Available on both products | USDⓈ-M only | COIN-M only |
| --- | --- | --- | --- |
| Top of book | `bookTicker`, `allBookTickers` | — | — |
| Depth | `depth`, `partialDepth` | `rpiDepth` | — |
| Trades | `aggregateTrades` | — | — |
| Candles | `candles`, `continuousCandles` | — | `indexCandles`, `markCandles` |
| Valuation | `markPrice` | `allMarkPrices`, `assetIndexes`, `compositeIndex` | `indexPrice` |
| Rolling statistics | `ticker`, `allTickers`, `miniTicker`, `allMiniTickers` | — | — |
| Forced orders | `liquidations`, `allLiquidations` | — | — |
| Lifecycle | `contractInfo` | `tradingSession` | — |

Private `userData` and typed `orderUpdates` require a listen key. They are separate from public channel factories. `pairMarkPrices` resolves eligible contracts on each collection. It uses existing symbol channels.

## Wire references

Check the venue's current [USDⓈ-M market data](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data), [USDⓈ-M trade API](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade) and [COIN-M trade API](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade) when choosing filters and parameters. Updates to a venue can precede a connector release.
