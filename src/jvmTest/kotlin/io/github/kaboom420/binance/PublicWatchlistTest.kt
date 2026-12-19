package io.github.kaboom420.binance

import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Check route sharing and symbol attribution with live quotes for 50 liquid perpetuals. */
class PublicWatchlistTest {
    @Test
    fun oneHundredChannelsUseTwoSockets() = runBlocking {
        val transport = CountingSockets()
        BinanceClient(ApiConfig(), transport).use { exchange ->
            val client = exchange.usdFutures
            val instruments = client.market.exchangeInfo().data.symbols
                .filter { it.status == "TRADING" && it.contractType == "PERPETUAL" && it.quoteAsset == "USDT" }
                .associateBy { it.symbol.value }
            val volumes = client.ticker24hrPriceChangeStatistics().data.jsonArray
            val symbols = volumes.map { it.jsonObject }
                .sortedByDescending { it.getValue("quoteVolume").jsonPrimitive.content.toDouble() }
                .mapNotNull { instruments[it.getValue("symbol").jsonPrimitive.content]?.symbol }
                .distinct().take(50)
            assertEquals(50, symbols.size)

            val subscriptions = symbols.flatMap {
                listOf(
                    client.channels.individualSymbolBookTickerStreams(it.value),
                    client.channels.markPriceStream(it.value, "1s"),
                )
            }
            val expected = subscriptions.associateWith { requireNotNull(it.publicName).substringBefore('@') }
            val missing = expected.keys.toMutableSet()
            assertEquals(100, missing.size)
            var received = 0
            withTimeoutOrNull(45.seconds) {
                exchange.stream(subscriptions.first(), *subscriptions.drop(1).toTypedArray()).first { event ->
                    val reported = event.data.jsonObject.getValue("s").jsonPrimitive.content
                    assertEquals(expected.getValue(event.topic), reported.lowercase())
                    received++
                    missing.remove(event.topic)
                    missing.isEmpty()
                }
            }

            val routes = transport.urls.map { it.substringAfter(".com/").substringBefore('/') }.sorted()
            println("Watchlist: ${symbols.size} symbols, ${expected.size - missing.size} channels, $received messages, $routes")
            assertEquals(listOf("market", "public"), routes)
            assertTrue(missing.isEmpty(), "No messages for $missing")
        }
    }

    private class CountingSockets(private val delegate: Transport = KtorTransport()) : Transport by delegate {
        val urls = ConcurrentLinkedQueue<String>()

        override fun socket(url: String): Flow<String> {
            urls.add(url)
            return delegate.socket(url)
        }
    }
}
