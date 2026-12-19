[Home](../README.md) / Migration · [Futures methods](coverage.md) · [Products](products.md)

# Upgrading to 0.3.0

Version 0.3.0 removes the separate Futures client introduced in 0.1.0.
Recompile every dependent Kotlin module against the new version. Named product methods
from the 0.2.0 catalogue remain available. No compatibility artifact is required.

## One owner

```kotlin
import io.github.kaboom420.binance.*
import kotlinx.coroutines.flow.first

suspend fun inspectMarket() {
    BinanceClient().use { client ->
        val linear = client.usdFutures
        val inverse = client.coinFutures
        val quote = linear.market.bookTicker(Symbol("BTCUSDT"))
        val book = inverse.watchOrderBook(Symbol("BTCUSD_PERP"), levels = 5).first()
        println(quote.data.bidPrice)
        println(book.bids.first().price)
    }
}
```

The parent owns all connections and the access policy. Reuse it for related calls.
Cancel the collectors you own, then close the parent. Never close a borrowed service.
A new client has its own lifecycle, credentials, clock and production permissions.

## Replace old calls

In this table, `client` is a `BinanceClient` and `api` is either `client.usdFutures` or
`client.coinFutures`. Use `client.futures(product)` when the product is known at runtime.

| Earlier code | 0.3.0 |
| --- | --- |
| `BinanceFutures()` | `BinanceClient()` with `client.usdFutures` |
| `BinanceConfig(product = Product.COIN_M)` | Select `client.coinFutures` or `BinanceProduct.COIN_FUTURES` |
| `BinanceConfig(credentials = keys)` | `ApiConfig(credentials = keys)` or `BinanceClient(keys)` |
| `BinanceFutures.demo(demoKeys)` | `BinanceClient.demo(demoKeys)` |
| `BinanceFutures.liveTrading(keys)` | `BinanceClient.liveTrading(keys)` after reviewing the [access policy](access.md) |
| `Endpoint` and a string map | [Generated product methods](products.md) or `client.request(operation, parameters)` with a registered `ApiOperation` and a `JsonObject` |
| `market`, `streams`, `account`, `batches` | `api.market`, `api.streams`, `api.account`, `api.batches` |
| Local `orderBook(symbol)` | `api.orderBookFlow(symbol)` for a fail-fast book, `api.watchOrderBook(symbol)` for recovery |
| `tradeFeed`, `watchOrderBook`, `pairMarkPrices` extensions | Members on `api`. Remove imports of the old extensions. |
| `Stream` factories and `streams.combined` | `client.stream(Channels.usdFutures.aggregateTradeStreams("BTCUSDT"))` |
| `event.stream` | `event.topic` for identity or `event.topic.publicName` for a public wire name |
| `BinanceException.Api` | `BinanceException.Rejected` with `operation`, `status`, `code` and `usage` |

## Details worth checking

- `api.orderBook("BTCUSDT")` is a generated one-shot REST method. Use [the stream guide](streams.md#keep-a-local-order-book) for a synchronized local book.
- Pass each topic once. The combined stream groups by destination and splits groups into sets of at most 100. A raw subscription leaves gap detection to the caller.
- Pass a symbol to USDⓈ-M position risk queries and the underlying pair to COIN-M. A COIN-M symbol such as `BTCUSD_PERP` belongs to the underlying pair `BTCUSD`.
- Pass ordinary Kotlin values or typed JSON, with no URL encoding. A [batch](batches.md) is a JSON array. The binding selects the correct signed form or query.
- Production orders remain disabled by default. A denied capability throws `BinanceException.AccessDenied` and includes `permission`. A Demo-only helper always throws `BinanceException.DemoOnly` against production.
- Keep checkpoints scoped to the exchange environment, product and contract. The [trade recorder](streams.md#resume-an-aggregate-trade-recorder) backfills public data only. Private order submissions are never replayed automatically.
