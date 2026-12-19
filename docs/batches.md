[Home](../README.md) / Batch orders &nbsp; · &nbsp; [WebSockets](streams.md) &nbsp; · &nbsp; [Coverage](coverage.md) &nbsp; · &nbsp; [Testing](testing.md)

# Batch orders and reconciliation

**Batch orders follow the client's environment.** Production order entry requires [explicit trading access](access.md). The examples on this page check for Demo before placing, amending or cancelling an order. The sample app and automated tests require no account.

A batch is one request for several independent operations. Acknowledgment, execution and settlement are different events. Some items can succeed while others fail. The connector does not split a batch, undo successful items or automatically repeat a write.

## Futures batches

The following limits apply to the typed `client.usdFutures.batches` and `client.coinFutures.batches` helpers.

| Operation | Typed API | Items | Identifier |
| --- | --- | ---: | --- |
| Place | `batches.place` | 1–5 | Distinct caller-assigned IDs |
| Amend limit orders | `batches.modify` | 1–5 | Symbol plus an exchange ID or client ID per item |
| Cancel | `batches.cancel` | 1–10 | One symbol, all exchange IDs or all client IDs |

These are the connector's input limits. Before using a demo account, review the [USDⓈ-M trading rules](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/rest-api/trade) or [COIN-M trading rules](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-coin-m-futures/api/rest-api/trade) for the selected contract.

## Configure a demo client

The following snippets use `io.github.kaboom420.binance.*` and `kotlinx.coroutines.flow.*`. Provide demo credentials in a trusted process. Keep them out of source control, mobile applications, browser code, logs and exception reports.

```kotlin
fun demoClient(credentials: Credentials): BinanceClient =
    BinanceClient.demo(credentials)
```

Use an API key and its matching HMAC secret for signed operations. Close the client when finished. The connector signs the encoded form body for placement and amendment. Cancellation uses a signed query. Timestamp and receive window are supplied automatically. Keep the host clock synchronized. Raw parameter values must be unescaped.

## Place and inspect every result

The prices, quantities and client IDs below are fixtures from the [compiled examples](../src/commonTest/kotlin/io/github/kaboom420/binance/Examples.kt). Choose valid tick and lot increments from `market.exchangeInfo()` and fresh IDs before a demo request. A `Decimal` preserves text and trailing zeros. The helper validates syntax and positivity. The exchange enforces instrument filters and account permissions.

```kotlin
suspend fun submitDemoBatch(demoClient: BinanceClient) {
    check(demoClient.environment == Environment.DEMO) { "A Demo client is required" }
    val symbol = Symbol("BTCUSDT")
    val order = BatchOrder.Limit(
        symbol = symbol, side = Side.BUY, clientOrderId = "idea-42-a",
        quantity = Decimal("0.001"), price = Decimal("41000.00"),
    )
    val orders = listOf(order, order.copy(clientOrderId = "idea-42-b", price = Decimal("40990.00")))
    val result = demoClient.usdFutures.batches.place(orders).data
    for (item in result.items) {
        val reference = orders[item.index].clientOrderId
        when (item) {
            is BatchItem.Acknowledged -> println("$reference accepted, status ${item.status}")
            is BatchItem.Rejected -> println("$reference rejected with ${item.code}")
            is BatchItem.Unconfirmed -> println("Reconcile $reference before taking action")
        }
    }
}
```

The batch can mix `BatchOrder.Limit` and `BatchOrder.Market`. Each client ID uses 1–36 ASCII letters, digits or characters from `. _ : / -`. Hedge mode requires an explicit `LONG` or `SHORT` leg. The typed API rejects `reduceOnly` on a hedge leg.

| Outcome | Meaning | Next action |
| --- | --- | --- |
| `Acknowledged` | The response identifiers match the request. | Save the exchange order ID and reconcile subsequent updates. |
| `Rejected` | An attributable exchange error was returned for this item. | Review the code and the submitted terms. |
| `Unconfirmed` | Missing, ambiguous or inconsistent response. | Query the original order by symbol and ID. Check private updates before any further action. |

`item.index` is the zero-based input index. The exchange can match orders in any order. If the response length differs from the input length, every item becomes unconfirmed. Conflicting IDs, duplicate exchange IDs for one symbol and ambiguous error codes such as `-1007` are also treated conservatively.

A top-level HTTP error, cancellation, timeout or malformed response can leave the entire request unresolved. Record the original client IDs **before** dispatch. A failed client call alone cannot establish that the exchange received nothing.

## Amend or cancel

Amendments use absolute replacement terms. The optional `modifyId` helps correlate subsequent amendments where the exchange echoes that field. A change can affect queue priority.

```kotlin
suspend fun amendDemoBatch(demoClient: BinanceClient, orderId: Long) {
    check(demoClient.environment == Environment.DEMO) { "A Demo client is required" }
    val replacement = Amendment(
        symbol = Symbol("BTCUSDT"),
        reference = OrderRef.Exchange(orderId),
        side = Side.BUY,
        quantity = Decimal("0.002"),
        price = Decimal("41010.00"),
        modifyId = 12L,
    )
    val result = demoClient.usdFutures.batches.modify(listOf(replacement)).data
    println("Acknowledged: ${result.allAcknowledged}")
}
```

Use `OrderRef.Exchange(id)` for exchange IDs or `OrderRef.Client(id)` for caller-assigned IDs. A cancellation can race with a fill. Inspect the final status and cumulative executed quantity.

```kotlin
suspend fun cancelDemoBatch(demoClient: BinanceClient) {
    check(demoClient.environment == Environment.DEMO) { "A Demo client is required" }
    val ids = listOf(OrderRef.Client("idea-42-a"), OrderRef.Client("idea-42-b"))
    val outcomes = demoClient.usdFutures.batches.cancel(Symbol("BTCUSDT"), ids).data
    println("Needs reconciliation: ${outcomes.needsReconciliation}")
}
```

## Options and other products

For [Options batch placement](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-options/api/rest-api/trade#place-multiple-orders), `client.options.placeMultipleOrders(orders)` takes a `JsonArray` of 1–10 orders. It returns the original JSON and rate-limit counters. Inspect every result and reconcile ambiguous outcomes against the Options account. The `BatchItem` types and the Futures limits above apply only to `BinanceClient.batches`.

An aggregate trade event groups market executions. A batch groups order instructions. Never infer the status of an individual order from public aggregate trades. Use the [product catalogue](products.md) to find the appropriate order lookup and private stream.

## Watch execution

Start the user stream with `client.usdFutures.account.startUserStream().data`. Keep the listen key private, renew it with `keepUserStream()` and call `closeUserStream()` when all users of that session are done. The connector does not schedule renewals. Coordinate the lifecycle across processes that share an API key.

```kotlin
suspend fun readOrderUpdates(client: BinanceClient, key: ListenKey) {
    val updates = client.usdFutures.streams.orderUpdates(key).take(2).toList()
    for (update in updates) {
        println("${update.symbol}  ${update.status}  cumulative ${update.filledQuantity}")
    }
}
```

`streams.orderUpdates(key)` selects `ORDER_TRADE_UPDATE` messages. `update.matches(ack)` checks the symbol and order identifiers. Match within the same account, environment and product. For other event types, use `streams.userData(key)` and inspect the [event schemas](https://developers.binance.com/en/docs/catalog/core-trading-derivatives-trading-usd-s-m-futures/api/ws-streams/~schemas). An amendment can return a numeric `modifyId` over REST and the same value as text in the event's `M` field. The connector decodes both as Kotlin `Long` values.

- `lastQuantity` and `lastPrice` describe the latest fill. `filledQuantity` is cumulative. Adding successive cumulative values overstates volume.
- `execution` describes the current event. `status` describes the resulting order state. A partial fill can be followed by another fill or cancellation.
- `ListenKeyExpired` ends the typed stream. Obtain a fresh session and compare known orders with REST after any interruption.
- When the exchange ID is known, use `client.usdFutures.account.order(symbol, orderId)`. Otherwise, query the original client ID through `queryOrder`.

```kotlin
suspend fun reconcile(client: BinanceClient, symbol: Symbol, clientId: String) =
    client.usdFutures.queryOrder(
        symbol = symbol.value,
        origClientOrderId = clientId,
    ).data
```

The tests cover signed bytes, response correlation, partial fills, ambiguous outcomes and retry behavior using synthetic credentials and fixtures. No authenticated exchange request was sent for this release. See the [verification matrix](testing.md).
