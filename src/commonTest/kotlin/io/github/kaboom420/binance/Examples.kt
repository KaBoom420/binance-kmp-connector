package io.github.kaboom420.binance

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList

// These snippets are compiled and exercised by ExamplesTest with a local transport.
// The caller owns the client, the checkpoint and any demo credentials.

internal suspend fun readQuote(client: BinanceClient) {
    val result = client.usdFutures.market.bookTicker(Symbol("BTCUSDT"))
    val quote = result.data
    println("Bid ${quote.bidPrice} / ask ${quote.askPrice}")
    println("Used weight in one minute: ${result.usage.weight["1m"]}")
}

internal suspend fun readRawStatistics(client: BinanceClient) {
    val response = client.usdFutures.openInterestStatistics(symbol = "BTCUSDT", period = "5m", limit = 2)
    println(response.data)
}

internal suspend fun readChannels(client: BinanceClient) {
    val channels = client.usdFutures.channels
    val events = client.stream(
        channels.individualSymbolBookTickerStreams("BTCUSDT"),
        channels.aggregateTradeStreams("BTCUSDT"),
    )
    events.take(3).collect { event ->
        println("${event.topic.publicName}  ${event.data}")
    }
}

internal suspend fun resumeTrades(client: BinanceClient, lastSavedId: Long) {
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

internal suspend fun readBook(client: BinanceClient) {
    val views = client.usdFutures.watchOrderBook(Symbol("BTCUSDT"), levels = 5, snapshotLimit = 100)
    val book = views.first()
    println("Best bid ${book.bids.first().price}, best ask ${book.asks.first().price}")
}

internal suspend fun closedCandles(client: BinanceClient) {
    val symbol = Symbol("BTCUSDT")
    val series = client.usdFutures.market.candles(symbol, Interval.M5, limit = 20).data
    val now = client.usdFutures.market.serverTime().data
    val closed = series.filter { it.closeTime < now }
    println(closed.lastOrNull()?.close)
}

internal suspend fun submitDemoBatch(demoClient: BinanceClient) {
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

internal suspend fun amendDemoBatch(demoClient: BinanceClient, orderId: Long) {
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

internal suspend fun cancelDemoBatch(demoClient: BinanceClient) {
    check(demoClient.environment == Environment.DEMO) { "A Demo client is required" }
    val ids = listOf(OrderRef.Client("idea-42-a"), OrderRef.Client("idea-42-b"))
    val outcomes = demoClient.usdFutures.batches.cancel(Symbol("BTCUSDT"), ids).data
    println("Needs reconciliation: ${outcomes.needsReconciliation}")
}

internal suspend fun readOrderUpdates(client: BinanceClient, key: ListenKey) {
    val updates = client.usdFutures.streams.orderUpdates(key).take(2).toList()
    for (update in updates) {
        println("${update.symbol}  ${update.status}  cumulative ${update.filledQuantity}")
    }
}
