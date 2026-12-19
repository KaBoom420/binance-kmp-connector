[Home](../README.md) / WebSockets &nbsp; · &nbsp; [Batch orders](batches.md) &nbsp; · &nbsp; [Coverage](coverage.md) &nbsp; · &nbsp; [Testing](testing.md)

# WebSocket streams and requests

Use `BinanceClient.stream` for push updates and `withWebSocket` for request and response calls. The [product catalogue](products.md) lists the available channels and commands. The [typed Futures helpers](#typed-futures-streams) add recovery and sequence validation.

## Subscribe to several products

The following example watches the same symbol in two markets. Both streams are public. It collects eight events in total, so a busy market can supply all eight.

```kotlin
import io.github.kaboom420.binance.*
import kotlinx.coroutines.flow.take

suspend fun watchMarkets() {
    BinanceClient().use { client ->
        val spot = Channels.spot.aggTrade("BTCUSDT")
        val perpetual = Channels.usdFutures.aggregateTradeStreams("BTCUSDT")
        client.stream(spot, perpetual).take(8).collect { event ->
            val market = if (event.topic === spot) "Spot" else "Perpetual"
            println("$market ${event.data}")
        }
    }
}
```

- A cold `Flow` opens connections when collected. Cancellation closes them. Reuse a single subscription with `shareIn` when several consumers need the same events.
- Topics are grouped by destination, delivery protocol and security. Each group is split into connections of up to 100 topics. Duplicate names on one route are rejected. A failure ends the merged collection. Each socket preserves its own order. Events from separate markets can arrive in either order.
- `event.topic` is the original topic instance. `event.data` holds the JSON object or array without the combined-stream envelope. Never log private payloads. Treat a listen key as a secret.
- This API does not replay missed events. An application that needs continuity must store checkpoints, fill gaps or rebuild its state. For Futures aggregate trades, see [the recorder](#resume-an-aggregate-trade-recorder).

See the [Spot stream protocol](https://developers.binance.com/en/docs/products/spot/web-socket-streams) and the [USDⓈ-M stream routes](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/websocket-market-streams/Connect).

## Send WebSocket requests

Use one session for related calls. The example runs two public [Spot WebSocket API](https://developers.binance.com/en/docs/products/spot/web-socket-api) requests concurrently. Replies are matched by ID even if the second one arrives first.

```kotlin
import io.github.kaboom420.binance.*
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

suspend fun requestSpotData() {
    BinanceClient().use { client ->
        client.spot.withWebSocket {
            coroutineScope {
                val clock = async { time() }
                val trades = async { tradesAggregate("BTCUSDT", limit = 3) }
                println(clock.await().result)
                println(trades.await().result)
            }
        }
    }
}
```

`withWebSocket` closes the connection when the block ends. The session accepts up to 256 pending calls. `ApiConfig.socketTimeout` defaults to 20 seconds for each send and reply. A call that times out or is cancelled releases its ID. Late replies cannot complete a different call. Disconnection fails pending calls. The client never replays requests automatically.

For [user data](https://developers.binance.com/en/docs/products/spot/user-data-stream), start **one** collector of `session.events` before subscribing and cancel it when done. Multiple collectors compete for events. The queue holds 256 unsolicited messages. If the consumer falls behind and the queue fills, the session fails so the application can reconnect and reconcile. An event or a successful RPC reply alone may not establish the final order status.

**Trading commands follow the same [access policy](access.md) as REST.** A timeout does not cancel an order. Persist the original client order ID and reconcile its status before deciding what to do next.

## Typed Futures streams

Choose a stream by what your application can tolerate losing. A price widget usually needs the latest quote. A trade recorder needs contiguous IDs. A local order book needs a verified snapshot and every relevant update after it.

| Goal | Start with | What happens after a disconnect |
| --- | --- | --- |
| Display the spread | `streams.bookTicker(symbol)` | Collection fails. Recollect to request fresh quotes. |
| Read aggregate executions as sent | `streams.aggregateTrades(symbol)` | Collection fails. Duplicates and gaps are the caller's responsibility. |
| Store aggregate executions in order | `tradeFeed(symbol, afterId = …)` | Reconnects within a budget and checks for missing aggregate IDs. |
| Render the top levels | `watchOrderBook(symbol)` | Rebuilds the verified book and notifies the caller before recovery. |
| Process each depth diff yourself | `streams.depth(symbol)` | Returns absolute level changes. Start a new snapshot sequence after failure. |
| Follow many symbols | `client.stream(…)` | Losing one route ends the entire group. |
| Reconcile private executions | `streams.orderUpdates(key)` | Reconcile account state and resubscribe. See [order updates](batches.md#watch-execution). |

Use `import io.github.kaboom420.binance.*` and `import kotlinx.coroutines.flow.*` for the snippets below. They run in a coroutine with a caller-owned `BinanceClient`. In the table, `streams` belongs to either `client.usdFutures` or `client.coinFutures`.

## One subscription per collector

All flows are cold. The first collection opens a socket, and cancellation releases it. `first()` and `take(n)` cancel the upstream subscription once satisfied. Collecting twice opens two subscriptions. For several in-process consumers, share a flow in a scope that owns the connection and handle failures before `shareIn`.

```kotlin
suspend fun readChannels(client: BinanceClient) {
    val channels = client.usdFutures.channels
    val events = client.stream(
        channels.individualSymbolBookTickerStreams("BTCUSDT"),
        channels.aggregateTradeStreams("BTCUSDT"),
    )
    events.take(3).collect { event ->
        println("${event.topic.publicName}  ${event.data}")
    }
}
```

`client.stream` returns a `TopicEvent` with the supplied topic and unwrapped JSON payload.
An array stays an array. Deduplicate identical topics before subscribing. Each connection
preserves event order. There is no global ordering across connections.

| Channel group | USDⓈ-M | COIN-M |
| --- | --- | --- |
| Depth and book ticker | `fstream` · `/public` | `dstream` |
| Candles, aggregate trades and marks | `fstream` · `/market` | `dstream` |
| User data | `fstream` · `/private` | `dstream` |

The connector supplies the host and the single or combined stream path. Private channels are opened separately. [USDⓈ-M public streams](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/public) and [market streams](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/market) describe the wire events.

### A watchlist of 50 symbols

```kotlin
suspend fun watchlist(client: BinanceClient, symbols: List<Symbol>) {
    require(symbols.isNotEmpty())
    val channels = client.usdFutures.channels
    val topics = symbols.distinctBy { it.value.lowercase() }.flatMap { symbol ->
        listOf(
            channels.individualSymbolBookTickerStreams(symbol.value),
            channels.markPriceStream(symbol.value, "1s"),
        )
    }
    client.stream(topics.first(), *topics.drop(1).toTypedArray()).collect { event ->
        println("${event.topic.publicName}  ${event.data}")
    }
}
```

For 50 distinct USDⓈ-M contracts this opens **two connections for 100 subscriptions**. The [live watchlist test](../src/jvmTest/kotlin/io/github/kaboom420/binance/PublicWatchlistTest.kt) counts socket opens and checks the symbol in every payload. Cancel and recollect to change the set. The client splits each group into sockets with up to 100 names. Keep proxy URL length limits in mind when choosing a group size.

For inverse contracts, `client.coinFutures.pairMarkPrices(Symbol("BTCUSD"))` finds trading contracts for the pair and combines the symbol-specific feeds. Recollect after expiry or listing to refresh the membership.

## Resume an aggregate trade recorder

An aggregate execution groups fills reported by the exchange. Its `id` is the cursor. `firstTradeId` and `lastTradeId` refer to the underlying trades. `quantity` is the total, while `normalQuantity` is the optional quantity excluding RPI fills. When `isBuyerMaker` is true, the aggressor sold. Read [Binance market data](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/market-data) for the corresponding REST fields.

```kotlin
suspend fun resumeTrades(client: BinanceClient, lastSavedId: Long) {
    val trades = client.usdFutures.tradeFeed(
        symbol = Symbol("BTCUSDT"),
        afterId = lastSavedId,
        maxBackfill = 500,
        reconnect = ReconnectPolicy(maxAttempts = 3),
        onReconnect = { println("Retry ${it.attempt} after ${it.delay}") },
    )
    trades.take(3).collect { event ->
        val trade = event.trade
        println("${event.source}  ${trade.id}  ${trade.aggressor}  ${trade.price}")
    }
}
```

1. Persist the environment, product, symbol and last committed aggregate ID together with the event. Use that compound key for idempotent writes.
2. On restart, pass `afterId`. A null cursor starts with the first live frame. A quiet contract may take time to produce that frame.
3. Suppose the checkpoint is 41 and the next live ID is 44. The flow requests 42 and 43 over REST, verifies the page and emits both with `TradeSource.REST`. It then emits 44 with `TradeSource.WEBSOCKET`. IDs at or below the cursor are ignored.
4. A gap over `maxBackfill` or an incomplete, duplicated or disordered page raises `BinanceException.TradeGap`. Earlier verified pages may already have reached the collector. Keep the last durable cursor and investigate before continuing.

The default backfill budget is 1,000 per gap. The maximum is 10,000, in pages of up to 1,000. Set it to zero to fail on a gap. The connector has no durable storage. Avoid `conflate` and dropping buffers in a recorder. A downstream write can still fail after an event was delivered.

## Keep a local order book

```kotlin
suspend fun readBook(client: BinanceClient) {
    val views = client.usdFutures.watchOrderBook(Symbol("BTCUSDT"), levels = 5, snapshotLimit = 100)
    val book = views.first()
    println("Best bid ${book.bids.first().price}, best ask ${book.asks.first().price}")
}
```

The book follows the [Futures snapshot and diff sequence](https://developers.binance.com/en/docs/products/derivatives-trading-usds-futures/websocket-market-streams/How-to-manage-a-local-order-book-correctly). Collection starts the diff stream first, buffers up to 256 updates at the handoff and then fetches a depth snapshot. An event must span the snapshot ID before the first view can be emitted. Later events must reference the previous final ID. A zero quantity removes a price. All other quantities replace the level's absolute size.

Price ordering uses decimal digits, preserving distinct prices even when a floating-point conversion would merge them. Each side is bounded by the snapshot depth. A quote beyond the verified range cannot establish that all better prices are known.

| Condition | `orderBookFlow` | `watchOrderBook` with recovery enabled |
| --- | --- | --- |
| Initial event misses the snapshot | `NO_BRIDGE` | New socket and snapshot |
| Broken previous-update chain | `SEQUENCE_GAP` | New socket and snapshot |
| Too few verified prices | `INSUFFICIENT_DEPTH` | After a valid view, refetch on the open socket at most once per 30 seconds. Otherwise reconnect. |
| Best bid reaches or exceeds best ask | `CROSSED` | New socket and snapshot |

Both callbacks are points to invalidate the current view. Make them quick. Never show an old quote as current while recovery is running.

```kotlin
suspend fun renderDepth(client: BinanceClient, symbol: Symbol, render: (Depth?) -> Unit) {
    try {
        client.usdFutures.watchOrderBook(
            symbol,
            levels = 10,
            snapshotLimit = 500,
            speed = DepthSpeed.MS_100,
            onSnapshotRefresh = { render(null) },
            onReconnect = { render(null) },
        ).collect { render(it) }
    } finally {
        render(null)
    }
}
```

`ReconnectPolicy()` allows five consecutive reconnects. A connection that stays up for a minute and then delivers an item restores the budget, so occasional outages over days do not end a collection. The initial delay ceiling is one second. It doubles up to 30 seconds, with jitter from half the ceiling to the ceiling. An in-place refresh keeps the socket open and does not consume an attempt. A budget of zero disables both kinds of book recovery. API rejections, protocol errors, collector failures and cancellation are terminal.

## Other streams

- `streams.candles(symbol, Interval.M5)` emits both forming and final candles. Key by open time and test `closed` before treating a bar as complete.
- `streams.markPrice(symbol)` provides the exchange mark, index and available funding information. A mark differs from the last trade price.
- `client.stream(client.usdFutures.channels.liquidationOrderStreams(symbol.value))` returns exchange snapshots. Several liquidations can collapse into a single event. Silence is insufficient evidence of zero liquidations.
- The [stream catalogue](products.md) lists partial depth, index candles, continuous contracts, tickers and product-specific channels.

[Next · Batch orders and reconciliation](batches.md)
