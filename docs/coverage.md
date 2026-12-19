[Home](../README.md) / Futures · [All products](products.md) · [Migration](migration.md)

# Futures reference

`BinanceClient.usdFutures` and `BinanceClient.coinFutures` expose generated operations and
typed helpers on the same object. Each helper calls the generated binding, so the parent
client selects the host, access policy, encoding and signer for both.

| Need | Entry point on either product |
| --- | --- |
| One JSON depth snapshot with usage counters | `orderBook("BTCUSDT", limit = 20)` |
| One decoded snapshot | `market.depth(Symbol("BTCUSDT"))` |
| A stream of price level changes | `streams.depth(Symbol("BTCUSDT"))` |
| A verified local book that stops on a gap | `orderBookFlow(Symbol("BTCUSDT"))` |
| A book with bounded recovery | [`watchOrderBook`](streams.md#keep-a-local-order-book) |
| Aggregate trades with checkpoints and backfill | [`tradeFeed`](streams.md#resume-an-aggregate-trade-recorder) |
| Private reads and user stream lifecycle | `account` |
| Placement, amendment and cancellation | [`batches`](batches.md) |

Use the correct contract symbol, such as `BTCUSD_PERP` for COIN-M. For an inverse position
risk query use the underlying pair, for example `client.coinFutures.account.positions(Symbol("BTCUSD"))`.
To choose the contract family at runtime, call `client.futures(product)`. Close the parent after
all consumers finish. See the [WebSocket guide](streams.md) for per-collector ownership.

## Using the catalogue

```kotlin
suspend fun readRawStatistics(client: BinanceClient) {
    val response = client.usdFutures.openInterestStatistics(symbol = "BTCUSDT", period = "5m", limit = 2)
    println(response.data)
}
```

The tables below list every Futures REST binding once per product. Method links lead to the
corresponding Binance specification. A dash in the grant column means that no additional
client-side production permission is needed. The exchange may still require credentials,
eligibility or account permissions. See [production access](access.md).

## USDⓈ-M

[95 REST methods](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/UsdFuturesApi.kt) · [WebSocket requests](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/UsdFuturesSocket.kt) · [Stream topics](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/UsdFuturesChannels.kt)

| Method | Verb | Route | Authentication | Grant |
| --- | --- | --- | --- | --- |
| [`accountInformationV2`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#account-information-v2) | GET | `/fapi/v2/account` | `SIGNED` | — |
| [`accountInformationV3`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#account-information-v3) | GET | `/fapi/v3/account` | `SIGNED` | — |
| [`futuresAccountBalanceV2`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#futures-account-balance-v2) | GET | `/fapi/v2/balance` | `SIGNED` | — |
| [`futuresAccountBalanceV3`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#futures-account-balance-v3) | GET | `/fapi/v3/balance` | `SIGNED` | — |
| [`futuresAccountConfiguration`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#futures-account-configuration) | GET | `/fapi/v1/accountConfig` | `SIGNED` | — |
| [`futuresTradingQuantitativeRulesIndicators`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#futures-trading-quantitative-rules-indicators) | GET | `/fapi/v1/apiTradingStatus` | `SIGNED` | — |
| [`getBnbBurnStatus`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#get-bnb-burn-status) | GET | `/fapi/v1/feeBurn` | `SIGNED` | — |
| [`getCurrentMultiAssetsMode`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#get-current-multi-assets-mode) | GET | `/fapi/v1/multiAssetsMargin` | `SIGNED` | — |
| [`getCurrentPositionMode`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#get-current-position-mode) | GET | `/fapi/v1/positionSide/dual` | `SIGNED` | — |
| [`getDownloadIdForFuturesOrderHistory`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#get-download-id-for-futures-order-history) | GET | `/fapi/v1/order/asyn` | `SIGNED` | — |
| [`getDownloadIdForFuturesTradeHistory`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#get-download-id-for-futures-trade-history) | GET | `/fapi/v1/trade/asyn` | `SIGNED` | — |
| [`getDownloadIdForFuturesTransactionHistory`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#get-download-id-for-futures-transaction-history) | GET | `/fapi/v1/income/asyn` | `SIGNED` | — |
| [`getFuturesOrderHistoryDownloadLinkById`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#get-futures-order-history-download-link-by-id) | GET | `/fapi/v1/order/asyn/id` | `SIGNED` | — |
| [`getFuturesTradeDownloadLinkById`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#get-futures-trade-download-link-by-id) | GET | `/fapi/v1/trade/asyn/id` | `SIGNED` | — |
| [`getFuturesTransactionHistoryDownloadLinkById`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#get-futures-transaction-history-download-link-by-id) | GET | `/fapi/v1/income/asyn/id` | `SIGNED` | — |
| [`getIncomeHistory`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#get-income-history) | GET | `/fapi/v1/income` | `SIGNED` | — |
| [`notionalAndLeverageBrackets`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#notional-and-leverage-brackets) | GET | `/fapi/v1/leverageBracket` | `SIGNED` | — |
| [`queryUserRateLimit`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#query-user-rate-limit) | GET | `/fapi/v1/rateLimit/order` | `SIGNED` | — |
| [`symbolConfiguration`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#symbol-configuration) | GET | `/fapi/v1/symbolConfig` | `SIGNED` | — |
| [`toggleBnbBurnOnFuturesTrade`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#toggle-bnb-burn-on-futures-trade) | POST | `/fapi/v1/feeBurn` | `SIGNED` | `ACCOUNT_SETTINGS` |
| [`userCommissionRate`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/account#user-commission-rate) | GET | `/fapi/v1/commissionRate` | `SIGNED` | — |
| [`acceptTheOfferedQuote`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/convert#accept-the-offered-quote) | POST | `/fapi/v1/convert/acceptQuote` | `SIGNED` | `TRADING` |
| [`listAllConvertPairs`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/convert#list-all-convert-pairs) | GET | `/fapi/v1/convert/exchangeInfo` | `PUBLIC` | — |
| [`orderStatus`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/convert#order-status) | GET | `/fapi/v1/convert/orderStatus` | `SIGNED` | — |
| [`sendQuoteRequest`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/convert#send-quote-request) | POST | `/fapi/v1/convert/getQuote` | `SIGNED` | `TRADING` |
| [`adlRisk`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#adl-risk) | GET | `/fapi/v1/symbolAdlRisk` | `PUBLIC` | — |
| [`assetIndex`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#asset-index) | GET | `/fapi/v1/assetIndex` | `PUBLIC` | — |
| [`basis`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#basis) | GET | `/futures/data/basis` | `PUBLIC` | — |
| [`checkServerTime`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#check-server-time) | GET | `/fapi/v1/time` | `PUBLIC` | — |
| [`compositeIndexSymbolInformation`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#composite-index-symbol-information) | GET | `/fapi/v1/indexInfo` | `PUBLIC` | — |
| [`compressedAggregateTradesList`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#compressed-aggregate-trades-list) | GET | `/fapi/v1/aggTrades` | `PUBLIC` | — |
| [`continuousContractKlineCandlestickData`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#continuous-contract-kline-candlestick-data) | GET | `/fapi/v1/continuousKlines` | `PUBLIC` | — |
| [`exchangeInformation`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#exchange-information) | GET | `/fapi/v1/exchangeInfo` | `PUBLIC` | — |
| [`getFundingRateHistory`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#get-funding-rate-history) | GET | `/fapi/v1/fundingRate` | `PUBLIC` | — |
| [`getFundingRateInfo`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#get-funding-rate-info) | GET | `/fapi/v1/fundingInfo` | `PUBLIC` | — |
| [`indexPriceKlineCandlestickData`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#index-price-kline-candlestick-data) | GET | `/fapi/v1/indexPriceKlines` | `PUBLIC` | — |
| [`klineCandlestickData`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#kline-candlestick-data) | GET | `/fapi/v1/klines` | `PUBLIC` | — |
| [`longShortRatio`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#long-short-ratio) | GET | `/futures/data/globalLongShortAccountRatio` | `PUBLIC` | — |
| [`markPrice`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#mark-price) | GET | `/fapi/v1/premiumIndex` | `PUBLIC` | — |
| [`markPriceKlineCandlestickData`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#mark-price-kline-candlestick-data) | GET | `/fapi/v1/markPriceKlines` | `PUBLIC` | — |
| [`oldTradesLookup`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#old-trades-lookup) | GET | `/fapi/v1/historicalTrades` | `API_KEY` | — |
| [`openInterest`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#open-interest) | GET | `/fapi/v1/openInterest` | `PUBLIC` | — |
| [`openInterestStatistics`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#open-interest-statistics) | GET | `/futures/data/openInterestHist` | `PUBLIC` | — |
| [`orderBook`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#order-book) | GET | `/fapi/v1/depth` | `PUBLIC` | — |
| [`premiumIndexKlineData`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#premium-index-kline-data) | GET | `/fapi/v1/premiumIndexKlines` | `PUBLIC` | — |
| [`quarterlyContractSettlementPrice`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#quarterly-contract-settlement-price) | GET | `/futures/data/delivery-price` | `PUBLIC` | — |
| [`queryIndexPriceConstituents`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#query-index-price-constituents) | GET | `/fapi/v1/constituents` | `PUBLIC` | — |
| [`queryInsuranceFundBalanceSnapshot`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#query-insurance-fund-balance-snapshot) | GET | `/fapi/v1/insuranceBalance` | `PUBLIC` | — |
| [`recentTradesList`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#recent-trades-list) | GET | `/fapi/v1/trades` | `PUBLIC` | — |
| [`rpiOrderBook`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#rpi-order-book) | GET | `/fapi/v1/rpiDepth` | `PUBLIC` | — |
| [`symbolOrderBookTicker`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#symbol-order-book-ticker) | GET | `/fapi/v1/ticker/bookTicker` | `PUBLIC` | — |
| [`symbolPriceTicker`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#symbol-price-ticker) | GET | `/fapi/v1/ticker/price` | `PUBLIC` | — |
| [`symbolPriceTickerV2`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#symbol-price-ticker-v2) | GET | `/fapi/v2/ticker/price` | `PUBLIC` | — |
| [`takerBuySellVolume`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#taker-buy-sell-volume) | GET | `/futures/data/takerlongshortRatio` | `PUBLIC` | — |
| [`testConnectivity`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#test-connectivity) | GET | `/fapi/v1/ping` | `PUBLIC` | — |
| [`ticker24hrPriceChangeStatistics`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#ticker24hr-price-change-statistics) | GET | `/fapi/v1/ticker/24hr` | `PUBLIC` | — |
| [`topTraderLongShortRatioAccounts`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#top-trader-long-short-ratio-accounts) | GET | `/futures/data/topLongShortAccountRatio` | `API_KEY` | — |
| [`topTraderLongShortRatioPositions`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#top-trader-long-short-ratio-positions) | GET | `/futures/data/topLongShortPositionRatio` | `API_KEY` | — |
| [`tradingSchedule`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data#trading-schedule) | GET | `/fapi/v1/tradingSchedule` | `PUBLIC` | — |
| [`classicPortfolioMarginAccountInformation`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/portfolio-margin-endpoints#classic-portfolio-margin-account-information) | GET | `/fapi/v1/pmAccountInfo` | `SIGNED` | — |
| [`accountTradeList`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#account-trade-list) | GET | `/fapi/v1/userTrades` | `SIGNED` | — |
| [`allOrders`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#all-orders) | GET | `/fapi/v1/allOrders` | `SIGNED` | — |
| [`autoCancelAllOpenOrders`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#auto-cancel-all-open-orders) | POST | `/fapi/v1/countdownCancelAll` | `SIGNED` | `TRADING` |
| [`cancelAlgoOrder`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#cancel-algo-order) | DELETE | `/fapi/v1/algoOrder` | `SIGNED` | `TRADING` |
| [`cancelAllAlgoOpenOrders`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#cancel-all-algo-open-orders) | DELETE | `/fapi/v1/algoOpenOrders` | `SIGNED` | `TRADING` |
| [`cancelAllOpenOrders`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#cancel-all-open-orders) | DELETE | `/fapi/v1/allOpenOrders` | `SIGNED` | `TRADING` |
| [`cancelMultipleOrders`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#cancel-multiple-orders) | DELETE | `/fapi/v1/batchOrders` | `SIGNED` | `TRADING` |
| [`cancelOrder`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#cancel-order) | DELETE | `/fapi/v1/order` | `SIGNED` | `TRADING` |
| [`changeInitialLeverage`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#change-initial-leverage) | POST | `/fapi/v1/leverage` | `SIGNED` | `ACCOUNT_SETTINGS` |
| [`changeMarginType`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#change-margin-type) | POST | `/fapi/v1/marginType` | `SIGNED` | `ACCOUNT_SETTINGS` |
| [`changeMultiAssetsMode`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#change-multi-assets-mode) | POST | `/fapi/v1/multiAssetsMargin` | `SIGNED` | `ACCOUNT_SETTINGS` |
| [`changePositionMode`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#change-position-mode) | POST | `/fapi/v1/positionSide/dual` | `SIGNED` | `ACCOUNT_SETTINGS` |
| [`currentAllAlgoOpenOrders`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#current-all-algo-open-orders) | GET | `/fapi/v1/openAlgoOrders` | `SIGNED` | — |
| [`currentAllOpenOrders`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#current-all-open-orders) | GET | `/fapi/v1/openOrders` | `SIGNED` | — |
| [`futuresTradfiPerpsContract`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#futures-tradfi-perps-contract) | POST | `/fapi/v1/stock/contract` | `SIGNED` | `AGREEMENTS` |
| [`getOrderModifyHistory`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#get-order-modify-history) | GET | `/fapi/v1/orderAmendment` | `SIGNED` | — |
| [`getPositionMarginChangeHistory`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#get-position-margin-change-history) | GET | `/fapi/v1/positionMargin/history` | `SIGNED` | — |
| [`modifyIsolatedPositionMargin`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#modify-isolated-position-margin) | POST | `/fapi/v1/positionMargin` | `SIGNED` | `ACCOUNT_SETTINGS` |
| [`modifyMultipleOrders`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#modify-multiple-orders) | PUT | `/fapi/v1/batchOrders` | `SIGNED` | `TRADING` |
| [`modifyOrder`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#modify-order) | PUT | `/fapi/v1/order` | `SIGNED` | `TRADING` |
| [`newAlgoOrder`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#new-algo-order) | POST | `/fapi/v1/algoOrder` | `SIGNED` | `TRADING` |
| [`newOrder`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#new-order) | POST | `/fapi/v1/order` | `SIGNED` | `TRADING` |
| [`placeMultipleOrders`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#place-multiple-orders) | POST | `/fapi/v1/batchOrders` | `SIGNED` | `TRADING` |
| [`positionAdlQuantileEstimation`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#position-adl-quantile-estimation) | GET | `/fapi/v1/adlQuantile` | `SIGNED` | — |
| [`positionInformationV2`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#position-information-v2) | GET | `/fapi/v2/positionRisk` | `SIGNED` | — |
| [`positionInformationV3`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#position-information-v3) | GET | `/fapi/v3/positionRisk` | `SIGNED` | — |
| [`queryAlgoOrder`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#query-algo-order) | GET | `/fapi/v1/algoOrder` | `SIGNED` | — |
| [`queryAllAlgoOrders`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#query-all-algo-orders) | GET | `/fapi/v1/allAlgoOrders` | `SIGNED` | — |
| [`queryCurrentOpenOrder`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#query-current-open-order) | GET | `/fapi/v1/openOrder` | `SIGNED` | — |
| [`queryOrder`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#query-order) | GET | `/fapi/v1/order` | `SIGNED` | — |
| [`testOrder`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#test-order) | POST | `/fapi/v1/order/test` | `SIGNED` | `TRADING` |
| [`usersForceOrders`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade#users-force-orders) | GET | `/fapi/v1/forceOrders` | `SIGNED` | — |
| [`closeUserDataStream`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/user-data-streams#close-user-data-stream) | DELETE | `/fapi/v1/listenKey` | `API_KEY` | — |
| [`keepaliveUserDataStream`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/user-data-streams#keepalive-user-data-stream) | PUT | `/fapi/v1/listenKey` | `API_KEY` | — |
| [`startUserDataStream`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/user-data-streams#start-user-data-stream) | POST | `/fapi/v1/listenKey` | `API_KEY` | — |

## COIN-M

[70 REST methods](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/CoinFuturesApi.kt) · [WebSocket requests](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/CoinFuturesSocket.kt) · [Stream topics](../src/commonMain/kotlin/io/github/kaboom420/binance/generated/CoinFuturesChannels.kt)

| Method | Verb | Route | Authentication | Grant |
| --- | --- | --- | --- | --- |
| [`accountInformation`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/account#account-information) | GET | `/dapi/v1/account` | `SIGNED` | — |
| [`futuresAccountBalance`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/account#futures-account-balance) | GET | `/dapi/v1/balance` | `SIGNED` | — |
| [`getCurrentPositionMode`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/account#get-current-position-mode) | GET | `/dapi/v1/positionSide/dual` | `SIGNED` | — |
| [`getDownloadIdForFuturesOrderHistory`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/account#get-download-id-for-futures-order-history) | GET | `/dapi/v1/order/asyn` | `SIGNED` | — |
| [`getDownloadIdForFuturesTradeHistory`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/account#get-download-id-for-futures-trade-history) | GET | `/dapi/v1/trade/asyn` | `SIGNED` | — |
| [`getDownloadIdForFuturesTransactionHistory`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/account#get-download-id-for-futures-transaction-history) | GET | `/dapi/v1/income/asyn` | `SIGNED` | — |
| [`getFuturesOrderHistoryDownloadLinkById`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/account#get-futures-order-history-download-link-by-id) | GET | `/dapi/v1/order/asyn/id` | `SIGNED` | — |
| [`getFuturesTradeDownloadLinkById`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/account#get-futures-trade-download-link-by-id) | GET | `/dapi/v1/trade/asyn/id` | `SIGNED` | — |
| [`getFuturesTransactionHistoryDownloadLinkById`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/account#get-futures-transaction-history-download-link-by-id) | GET | `/dapi/v1/income/asyn/id` | `SIGNED` | — |
| [`getIncomeHistory`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/account#get-income-history) | GET | `/dapi/v1/income` | `SIGNED` | — |
| [`notionalBracketForPair`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/account#notional-bracket-for-pair) | GET | `/dapi/v1/leverageBracket` | `SIGNED` | — |
| [`notionalBracketForSymbol`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/account#notional-bracket-for-symbol) | GET | `/dapi/v2/leverageBracket` | `SIGNED` | — |
| [`userCommissionRate`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/account#user-commission-rate) | GET | `/dapi/v1/commissionRate` | `SIGNED` | — |
| [`basis`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#basis) | GET | `/futures/data/basis` | `PUBLIC` | — |
| [`checkServerTime`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#check-server-time) | GET | `/dapi/v1/time` | `PUBLIC` | — |
| [`compressedAggregateTradesList`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#compressed-aggregate-trades-list) | GET | `/dapi/v1/aggTrades` | `PUBLIC` | — |
| [`continuousContractKlineCandlestickData`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#continuous-contract-kline-candlestick-data) | GET | `/dapi/v1/continuousKlines` | `PUBLIC` | — |
| [`exchangeInformation`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#exchange-information) | GET | `/dapi/v1/exchangeInfo` | `PUBLIC` | — |
| [`getFundingRateHistoryOfPerpetualFutures`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#get-funding-rate-history-of-perpetual-futures) | GET | `/dapi/v1/fundingRate` | `PUBLIC` | — |
| [`getFundingRateInfo`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#get-funding-rate-info) | GET | `/dapi/v1/fundingInfo` | `PUBLIC` | — |
| [`indexPriceAndMarkPrice`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#index-price-and-mark-price) | GET | `/dapi/v1/premiumIndex` | `PUBLIC` | — |
| [`indexPriceKlineCandlestickData`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#index-price-kline-candlestick-data) | GET | `/dapi/v1/indexPriceKlines` | `PUBLIC` | — |
| [`klineCandlestickData`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#kline-candlestick-data) | GET | `/dapi/v1/klines` | `PUBLIC` | — |
| [`longShortRatio`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#long-short-ratio) | GET | `/futures/data/globalLongShortAccountRatio` | `PUBLIC` | — |
| [`markPriceKlineCandlestickData`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#mark-price-kline-candlestick-data) | GET | `/dapi/v1/markPriceKlines` | `PUBLIC` | — |
| [`oldTradesLookup`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#old-trades-lookup) | GET | `/dapi/v1/historicalTrades` | `API_KEY` | — |
| [`openInterest`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#open-interest) | GET | `/dapi/v1/openInterest` | `PUBLIC` | — |
| [`openInterestStatistics`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#open-interest-statistics) | GET | `/futures/data/openInterestHist` | `PUBLIC` | — |
| [`orderBook`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#order-book) | GET | `/dapi/v1/depth` | `PUBLIC` | — |
| [`premiumIndexKlineData`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#premium-index-kline-data) | GET | `/dapi/v1/premiumIndexKlines` | `PUBLIC` | — |
| [`queryIndexPriceConstituents`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#query-index-price-constituents) | GET | `/dapi/v1/constituents` | `PUBLIC` | — |
| [`recentTradesList`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#recent-trades-list) | GET | `/dapi/v1/trades` | `PUBLIC` | — |
| [`symbolOrderBookTicker`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#symbol-order-book-ticker) | GET | `/dapi/v1/ticker/bookTicker` | `PUBLIC` | — |
| [`symbolPriceTicker`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#symbol-price-ticker) | GET | `/dapi/v1/ticker/price` | `PUBLIC` | — |
| [`takerBuySellVolume`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#taker-buy-sell-volume) | GET | `/futures/data/takerBuySellVol` | `PUBLIC` | — |
| [`testConnectivity`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#test-connectivity) | GET | `/dapi/v1/ping` | `PUBLIC` | — |
| [`ticker24hrPriceChangeStatistics`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#ticker24hr-price-change-statistics) | GET | `/dapi/v1/ticker/24hr` | `PUBLIC` | — |
| [`topTraderLongShortRatioAccounts`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#top-trader-long-short-ratio-accounts) | GET | `/futures/data/topLongShortAccountRatio` | `PUBLIC` | — |
| [`topTraderLongShortRatioPositions`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/market-data#top-trader-long-short-ratio-positions) | GET | `/futures/data/topLongShortPositionRatio` | `PUBLIC` | — |
| [`accountTradeList`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#account-trade-list) | GET | `/dapi/v1/userTrades` | `SIGNED` | — |
| [`allOrders`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#all-orders) | GET | `/dapi/v1/allOrders` | `SIGNED` | — |
| [`autoCancelAllOpenOrders`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#auto-cancel-all-open-orders) | POST | `/dapi/v1/countdownCancelAll` | `SIGNED` | `TRADING` |
| [`cancelAlgoOrder`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#cancel-algo-order) | DELETE | `/dapi/v1/algoOrder` | `SIGNED` | `TRADING` |
| [`cancelAllAlgoOpenOrders`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#cancel-all-algo-open-orders) | DELETE | `/dapi/v1/algoOpenOrders` | `SIGNED` | `TRADING` |
| [`cancelAllOpenOrders`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#cancel-all-open-orders) | DELETE | `/dapi/v1/allOpenOrders` | `SIGNED` | `TRADING` |
| [`cancelMultipleOrders`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#cancel-multiple-orders) | DELETE | `/dapi/v1/batchOrders` | `SIGNED` | `TRADING` |
| [`cancelOrder`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#cancel-order) | DELETE | `/dapi/v1/order` | `SIGNED` | `TRADING` |
| [`changeInitialLeverage`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#change-initial-leverage) | POST | `/dapi/v1/leverage` | `SIGNED` | `ACCOUNT_SETTINGS` |
| [`changeMarginType`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#change-margin-type) | POST | `/dapi/v1/marginType` | `SIGNED` | `ACCOUNT_SETTINGS` |
| [`changePositionMode`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#change-position-mode) | POST | `/dapi/v1/positionSide/dual` | `SIGNED` | `ACCOUNT_SETTINGS` |
| [`currentAllAlgoOpenOrders`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#current-all-algo-open-orders) | GET | `/dapi/v1/openAlgoOrders` | `SIGNED` | — |
| [`currentAllOpenOrders`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#current-all-open-orders) | GET | `/dapi/v1/openOrders` | `SIGNED` | — |
| [`getOrderModifyHistory`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#get-order-modify-history) | GET | `/dapi/v1/orderAmendment` | `SIGNED` | — |
| [`getPositionMarginChangeHistory`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#get-position-margin-change-history) | GET | `/dapi/v1/positionMargin/history` | `SIGNED` | — |
| [`modifyIsolatedPositionMargin`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#modify-isolated-position-margin) | POST | `/dapi/v1/positionMargin` | `SIGNED` | `ACCOUNT_SETTINGS` |
| [`modifyMultipleOrders`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#modify-multiple-orders) | PUT | `/dapi/v1/batchOrders` | `SIGNED` | `TRADING` |
| [`modifyOrder`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#modify-order) | PUT | `/dapi/v1/order` | `SIGNED` | `TRADING` |
| [`newAlgoOrder`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#new-algo-order) | POST | `/dapi/v1/algoOrder` | `SIGNED` | `TRADING` |
| [`newOrder`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#new-order) | POST | `/dapi/v1/order` | `SIGNED` | `TRADING` |
| [`placeMultipleOrders`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#place-multiple-orders) | POST | `/dapi/v1/batchOrders` | `SIGNED` | `TRADING` |
| [`positionAdlQuantileEstimation`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#position-adl-quantile-estimation) | GET | `/dapi/v1/adlQuantile` | `SIGNED` | — |
| [`positionInformation`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#position-information) | GET | `/dapi/v1/positionRisk` | `SIGNED` | — |
| [`queryAlgoOrder`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#query-algo-order) | GET | `/dapi/v1/algoOrder` | `SIGNED` | — |
| [`queryAllAlgoOrders`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#query-all-algo-orders) | GET | `/dapi/v1/allAlgoOrders` | `SIGNED` | — |
| [`queryCurrentOpenOrder`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#query-current-open-order) | GET | `/dapi/v1/openOrder` | `SIGNED` | — |
| [`queryOrder`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#query-order) | GET | `/dapi/v1/order` | `SIGNED` | — |
| [`usersForceOrders`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade#users-force-orders) | GET | `/dapi/v1/forceOrders` | `SIGNED` | — |
| [`closeUserDataStream`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/user-data-streams#close-user-data-stream) | DELETE | `/dapi/v1/listenKey` | `API_KEY` | — |
| [`keepaliveUserDataStream`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/user-data-streams#keepalive-user-data-stream) | PUT | `/dapi/v1/listenKey` | `API_KEY` | — |
| [`startUserDataStream`](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/user-data-streams#start-user-data-stream) | POST | `/dapi/v1/listenKey` | `API_KEY` | — |
