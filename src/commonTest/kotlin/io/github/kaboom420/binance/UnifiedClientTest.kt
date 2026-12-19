package io.github.kaboom420.binance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest

class UnifiedClientTest {
    @Test
    fun generatedAndTypedCallsShareCredentialsPolicyAndLifetime() = runTest {
        val tape = Tape()
        val parent = BinanceClient(ApiConfig(credentials = demo().credentials), tape)
        val usd = parent.usdFutures
        val coin = parent.coinFutures
        val savedFeed = coin.tradeFeed(inverse)
        val savedBook = usd.watchOrderBook(btc)
        parent.use {
            assertSame(usd, parent.futures(BinanceProduct.USD_FUTURES))
            assertSame(coin, parent.futures(BinanceProduct.COIN_FUTURES))
            assertSame(Channels.usdFutures, usd.channels)
            assertSame(Channels.coinFutures, coin.channels)
            assertFailsWith<IllegalArgumentException> { parent.futures(BinanceProduct.SPOT) }
            parent.spot.ping()
            for ((api, symbol) in listOf(usd to btc, coin to inverse)) {
                api.market.ping()
                val reason = assertFailsWith<BinanceException.AccessDenied> {
                    api.account.limitOrder(symbol, Side.BUY, Decimal("1"), Decimal("2"), "test-only")
                }
                assertEquals(ProductionPermission.TRADING, reason.permission)
                assertEquals(api.product, reason.operation.product)
            }
            val raw = assertFailsWith<BinanceException.AccessDenied> {
                usd.newOrder(symbol = btc.value, side = "BUY", type = "MARKET", quantity = Decimal("1"))
            }
            assertSame(usdRest("newOrder"), raw.operation)
            assertEquals(
                listOf("api.binance.com", "fapi.binance.com", "dapi.binance.com"),
                tape.requests.map { it.url.substringAfter("https://").substringBefore('/') },
            )
            tape.requests.forEach { request -> assertNull(request.key) }
        }
        parent.close()
        assertEquals(1, tape.closed)
        assertFailsWith<IllegalStateException> { savedFeed.first() }
        assertFailsWith<IllegalStateException> { savedBook.first() }
        assertFailsWith<IllegalStateException> { usd.testConnectivity() }
        assertFailsWith<IllegalStateException> { coin.market.ping() }
        assertTrue(tape.sockets.isEmpty())
        assertEquals(3, tape.requests.size)
    }

    @Test
    fun bothProductsRecoverFromTheirOwnRegisteredTopicsAndRestSnapshots() = runTest {
        val tape = Tape()
        BinanceClient(demo(), tape).use { client ->
            for ((api, symbol) in listOf(client.usdFutures to btc, client.coinFutures to inverse)) {
                val linear = api === client.usdFutures
                val prefix = if (linear) "f" else "d"
                val host = "https://demo-${prefix}api.binance.com/${prefix}api/v1"
                val stream = "wss://demo-${prefix}stream.binance.com"
                val aggregate = if (linear) client.usdFutures.channels.aggregateTradeStreams(symbol.value)
                else client.coinFutures.channels.aggregateTradeStreams(symbol.value)
                val diff = if (linear) client.usdFutures.channels.diffBookDepthStreams(symbol.value, "100ms")
                else client.coinFutures.channels.diffBookDepthStreams(symbol.value, "100ms")
                fun trade(id: Long) =
                    """{"s":"${symbol.value}","a":$id,"p":"10","q":"3","f":1,"l":4,"T":19,"m":true}"""
                tape.messages = { flowOf(trade(12), trade(13)) }
                tape.reply = { Reply(200, "[${trade(11)}]", emptyMap()) }
                val trades = api.tradeFeed(symbol, afterId = 10).take(3).toList()
                assertEquals(listOf(11L, 12L, 13L), trades.map { it.trade.id })
                assertEquals(TradeSource.REST, trades.first().source)
                assertEquals("$host/aggTrades?symbol=${symbol.value}&fromId=11&limit=1", tape.requests.last().url)
                val market = if (linear) "/market" else ""
                assertEquals("$stream$market/ws/${aggregate.publicName}", tape.sockets.last())

                val snapshot = """{"lastUpdateId":10,"bids":[["9","1"],["8","1"]],"asks":[["11","1"],["12","1"]]}"""
                val tick = """{"s":"${symbol.value}","E":9,"T":8,"U":9,"u":11,"pu":8,"b":[],"a":[]}"""
                tape.messages = { flowOf(tick) }
                tape.reply = { Reply(200, snapshot, emptyMap()) }
                val book = api.watchOrderBook(symbol, levels = 1, snapshotLimit = 5, speed = DepthSpeed.MS_100).first()
                assertEquals(11L, book.lastUpdateId)
                assertEquals("$host/depth?symbol=${symbol.value}&limit=5", tape.requests.last().url)
                val route = if (linear) "/public" else ""
                assertEquals("$stream$route/ws/${diff.publicName}", tape.sockets.last())
            }
            assertEquals(4, tape.requests.size)
            assertEquals(4, tape.sockets.size)
            tape.requests.forEach { request -> assertNull(request.key) }
        }
        assertEquals(1, tape.closed)
    }
}
