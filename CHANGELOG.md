# Changelog

## Unreleased

- `tradeFeed` and `watchOrderBook` count consecutive reconnects. A connection that stays up for a minute restores the budget, so a long-running feed no longer ends after five outages spread over days.
- A WebSocket API session that nobody collects `events` from keeps the newest 256 events and stays open. Once a collector starts, an overflow still closes the connection.
- `BinanceException.DemoOnly.permission` names the missing production capability and is null for Demo-only helpers.

## [0.2.0](https://github.com/KaBoom420/binance-kmp-connector/releases/tag/v0.2.0) · 2026-12-19

### Product APIs

- Added `BinanceClient` with [38 products](docs/products.md) including Spot, USDⓈ-M and COIN-M Futures, Options, Margin, Portfolio Margin, Wallet, Convert and Earn.
- Generated named Kotlin functions for 954 REST operations, 85 WebSocket commands and 100 stream templates. Every binding has a direct link to the corresponding Binance reference. [Reproduce the catalogue checks](catalog/README.md).
- Added concurrent [WebSocket requests](docs/streams.md#send-websocket-requests), private event delivery, grouped subscriptions across products and cancellation handling. Failed requests are never replayed automatically.
- Added a public Spot stream and a Spot WebSocket RPC mode to the [sample](samples/market-reader/src/main/kotlin/Main.kt).

### Safety and compatibility

- Existing constructors keep production trading disabled. Use `BinanceClient.liveTrading(keys)` or `BinanceFutures.liveTrading(keys)` for explicit order entry. Other capabilities require their own permissions. The [access guide](docs/access.md) covers Demo, credentials and migration.
- Added external signing support and separate credentials for restricted partner APIs. Product access remains subject to Binance approval.
- Kept the typed Futures helpers, including [partial batch results](docs/batches.md), the trade recorder and synchronized books. The 164 helper routes overlap the catalogue totals.
- Recompile consumers and handle `BinanceException.AccessDenied` and `BinanceException.Rejected` in exhaustive exception handling.
- Published through GitHub with local Maven artifacts, offline KDoc and SHA-256 checksums. Maven Central is pending. See [the test matrix and limitations](docs/testing.md) before integrating.

## [0.1.0](https://github.com/KaBoom420/binance-kmp-connector/releases/tag/v0.1.0) · 2026-12-19

Initial source release for Binance USDⓈ-M and COIN-M Futures.

### Market data

- Typed quotes, depth, candles, executions, funding, open interest and contract information.
- A [REST catalogue](docs/coverage.md) of 95 operations spanning 164 product-specific routes. Request signing uses the exact encoded query sent on the wire.
- Cold WebSocket flows, combined subscriptions grouped by route, and automatic discovery of active contracts for pair mark prices.
- Ordered aggregate trades with bounded REST backfill. Each recovered execution carries its source.
- Local order books with precise price ordering, sequence checks and snapshot replacement on an intact connection.

### Account and demo tools

- Signed account reads, listen-key lifecycle, typed order updates and public response counters.
- Demo-only batch placement, modification and cancellation. Per-item results distinguish acknowledged, rejected and unconfirmed outcomes.
- Production signed changes are blocked. The connector has no automatic order retry policy.

### Distribution

- JVM, Android, Linux x64, macOS arm64, iOS arm64, iOS Simulator arm64, JavaScript and Wasm JS.
- Versioned KDoc, offline HTML reference, an executable market reader and ABI baselines.
- Available on GitHub as source and a starter ZIP with a prebuilt local Maven repository. Maven Central publication is pending. See [verification](docs/testing.md) for what was exercised with live data and what was simulated.
