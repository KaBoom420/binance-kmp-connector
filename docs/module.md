# Module Binance KMP Connector

A Kotlin Multiplatform client for linear and inverse Binance Futures. Use a single [io.github.kaboom420.binance.BinanceFutures] instance per product and environment. REST operations suspend. WebSocket subscriptions start on collection and close on cancellation.

## First steps

1. Query [io.github.kaboom420.binance.MarketData.bookTicker] for a best bid and ask.
2. Follow [io.github.kaboom420.binance.tradeFeed] for ordered trades with bounded gap recovery.
3. Build a local book with [io.github.kaboom420.binance.watchOrderBook].
4. Review the [batch order guide](https://github.com/KaBoom420/binance-kmp-connector/blob/v0.1.0/docs/batches.md) before sending demo requests.

Production order entry and signed account changes are blocked. The [coverage table](https://github.com/KaBoom420/binance-kmp-connector/blob/v0.1.0/docs/coverage.md) lists the available operations.

# Package io.github.kaboom420.binance

Clients, subscriptions, market models and error types. Prices, quantities and rates use [io.github.kaboom420.binance.Decimal]. All exchange timestamps are epoch milliseconds unless documented otherwise. Use [io.github.kaboom420.binance.BinanceException] to distinguish transport failures, API errors and sequence gaps.
