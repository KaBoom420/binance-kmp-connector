package io.github.kaboom420.binance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Included only when -Plive=true is set. Exercises the platform's real transport. */
class PublicEngineTest {
    @Test
    fun https() = runTest(timeout = 40.seconds) {
        withContext(Dispatchers.Default) {
            BinanceClient().use { exchange ->
                val api = exchange.usdFutures
                val result = api.market.depth(Symbol("BTCUSDT"), 5)
                assertEquals(5, result.data.asks.size)
                assertEquals(5, result.data.bids.size)
            }
        }
    }

    @Test
    fun spotReadsAndDuplexRequests() = runTest(timeout = 55.seconds) {
        withContext(Dispatchers.Default) {
            BinanceClient().use { client ->
                val trades = client.spot.aggTrades("BTCUSDT", limit = 2)
                assertEquals(2, trades.data.jsonArray.size)
                client.spot.withWebSocket {
                    assertEquals(200, ping().status)
                    assertTrue("serverTime" in time().result.jsonObject)
                    val recent = tradesAggregate("BTCUSDT", limit = 2)
                    assertEquals(2, recent.result.jsonArray.size)
                }
                val topic = Channels.spot.aggTrade("BTCUSDT")
                val event = withTimeout(25.seconds) { client.stream(topic).first() }
                assertEquals(topic, event.topic)
                assertEquals("BTCUSDT", event.data.jsonObject.getValue("s").jsonPrimitive.content)
            }
        }
    }

    @Test
    fun wss() = runTest(timeout = 45.seconds) {
        withContext(Dispatchers.Default) {
            BinanceClient().use { exchange ->
                val api = exchange.usdFutures
                val symbol = Symbol("BTCUSDT")
                val quote = withTimeout(30.seconds) { api.streams.bookTicker(symbol).first() }
                assertEquals(symbol, quote.symbol)
                assertTrue(quote.lastUpdateId > 0)
            }
        }
    }
}
