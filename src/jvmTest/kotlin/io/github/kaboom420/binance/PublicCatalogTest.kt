package io.github.kaboom420.binance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Public reads only. No environment variables, API keys, session logins or order endpoints. */
class PublicCatalogTest {
    @Test
    fun spotRestAndConcurrentRpc() = read {
        spot.ping()
        val latest = spot.aggTrades("BTCUSDT", limit = 2).data.jsonArray
        assertEquals(2, latest.size)
        val start = latest.first().jsonObject.getValue("a").jsonPrimitive.content.toLong()
        spot.withWebSocket {
            coroutineScope {
                val time = async { time() }
                val trades = async { tradesAggregate("BTCUSDT", fromId = start, limit = 2) }
                val depth = async { depth("BTCUSDT", limit = 5) }
                assertEquals(200, time.await().status)
                assertEquals(5, depth.await().result.jsonObject.getValue("bids").jsonArray.size)
                assertEquals(latest, trades.await().result.jsonArray)
            }
        }
    }

    @Test
    fun spotFeeds() = read {
        val trades = Channels.spot.aggTrade("BTCUSDT")
        val prices = Channels.spot.bookTicker("BTCUSDT")
        val updates = Channels.spot.diffBookDepth("BTCUSDT", "100ms")
        val seen = mutableSetOf<StreamTopic>()
        stream(trades, prices, updates).first { event ->
            val row = event.data.jsonObject
            assertEquals("BTCUSDT", row.getValue("s").jsonPrimitive.content)
            when (event.topic) {
                trades -> assertTrue(row.getValue("a").jsonPrimitive.content.toLong() > 0)
                prices -> assertTrue("b" in row && "a" in row)
                updates -> assertTrue("U" in row && "u" in row)
                else -> error("Unrequested subscription")
            }
            seen += event.topic
            seen.size == 3
        }
    }

    @Test
    fun futuresRpc() = read {
        usdFutures.withWebSocket {
            val result = orderBook("BTCUSDT", 5)
            assertEquals(5, result.result.jsonObject.getValue("asks").jsonArray.size)
        }
    }

    @Test
    fun separateFuturesHosts() = read {
        val trades = Channels.usdFutures.aggregateTradeStreams("BTCUSDT")
        val prices = Channels.usdFutures.individualSymbolBookTickerStreams("BTCUSDT")
        val inverse = Channels.coinFutures.aggregateTradeStreams("BTCUSD_PERP")
        val seen = mutableSetOf<StreamTopic>()
        stream(trades, prices, inverse).first {
            assertEquals(if (it.topic == inverse) "BTCUSD_PERP" else "BTCUSDT",
                it.data.jsonObject.getValue("s").jsonPrimitive.content)
            seen += it.topic
            seen.size == 3
        }
    }

    @Test
    fun optionsRestAndIndexStream() = read {
        options.testConnectivity()
        assertTrue("serverTime" in options.checkServerTime().data.jsonObject)
        val index = Channels.options.indexPriceStreams()
        assertEquals(index, stream(index).first().topic)
    }

    @Test
    fun alphaRestAndCombinedStream() = read {
        val info = alpha.getExchangeInfo().data.jsonObject
        assertTrue("data" in info)
        val channel = Channels.alpha.allMiniTickerStream()
        assertEquals(channel, stream(channel).first().topic)
    }

    @Test
    fun publicProductStatus() = read {
        assertTrue("status" in wallet.systemStatus().data.jsonObject)
        portfolioMargin.testConnectivity()
    }

    @Test
    fun spotDemoIsIndependent() = runBlocking {
        BinanceClient.demo().use { client ->
            assertFalse(client.liveTradingEnabled)
            client.spot.ping()
            client.spot.withWebSocket { assertEquals(200, ping().status) }
        }
    }

    private fun read(block: suspend BinanceClient.() -> Unit) = runBlocking {
        withTimeout(45.seconds) {
            BinanceClient().use {
                assertFalse(it.liveTradingEnabled)
                it.block()
            }
        }
    }
}
