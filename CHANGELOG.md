# Changelog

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
