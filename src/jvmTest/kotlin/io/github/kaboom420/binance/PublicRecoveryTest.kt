package io.github.kaboom420.binance

import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/**
 * Interrupt our own public subscriptions at the local transport boundary. No network settings,
 * test accounts or exchange state are changed. All callbacks share the runBlocking event loop.
 */
class PublicRecoveryTest {
    @Test
    fun interruptedTradeFeedRecoversTheWithheldExecutionFromRest() = runBlocking {
        var withheld: AggregateTrade? = null
        var packets = 0
        val wire = ControlledWire { text ->
            when (++packets) {
                1 -> true
                2 -> {
                    withheld = json.decodeFromString<AggregateTrade>(text)
                    false
                }
                else -> throw IOException("Local interruption after a withheld event")
            }
        }
        BinanceClient(ApiConfig(), wire).use { exchange ->
            val client = exchange.usdFutures
            var last: Long? = null
            var recovered = false
            var reconnects = 0
            var replayed = 0
            val live = withTimeout(60.seconds) {
                client.tradeFeed(btc, maxBackfill = 5_000, reconnect = ReconnectPolicy(1)) {
                    assertIs<BinanceException.Transport>(it.cause)
                    reconnects++
                }.first { event ->
                    last?.let { assertEquals(it + 1, event.trade.id) }
                    last = event.trade.id
                    if (event.source == TradeSource.REST) {
                        replayed++
                        if (event.trade.id == withheld?.id) {
                            val original = assertNotNull(withheld)
                            assertEquals(original.price, event.trade.price)
                            assertEquals(original.quantity, event.trade.quantity)
                            assertEquals(original.tradeTime, event.trade.tradeTime)
                            recovered = true
                        }
                    }
                    wire.connections == 2 && event.source == TradeSource.WEBSOCKET
                }
            }
            assertTrue(recovered)
            assertTrue(live.trade.id > assertNotNull(withheld).id)
            assertEquals(1, reconnects)
            assertEquals(2, wire.connections)
            assertEquals(0, wire.active)
            println("Replayed $replayed consecutive aggregates before the next live trade")
        }
    }

    @Test
    fun missingDepthDiffRequiresANewSequenceAndSnapshot() = runBlocking {
        var published = false
        var skippedId: Long? = null
        val wire = ControlledWire { text ->
            if (published && skippedId == null) {
                skippedId = json.parseToJsonElement(text).jsonObject.getValue("u").jsonPrimitive.long
                false
            } else true
        }
        BinanceClient(ApiConfig(), wire).use { exchange ->
            val client = exchange.usdFutures
            var reconnects = 0
            val rebuilt = withTimeout(45.seconds) {
                client.watchOrderBook(btc, levels = 10, speed = DepthSpeed.MS_100, reconnect = ReconnectPolicy(1)) {
                    assertEquals(BookIssue.SEQUENCE_GAP, assertIs<BinanceException.BookOutOfSync>(it.cause).reason)
                    reconnects++
                }.first { book ->
                    if (wire.connections == 1) {
                        skippedId?.let { assertTrue(book.lastUpdateId < it) }
                        published = true
                    }
                    wire.connections == 2
                }
            }
            assertTrue(rebuilt.lastUpdateId > assertNotNull(skippedId))
            assertEquals(10, rebuilt.bids.size)
            assertEquals(10, rebuilt.asks.size)
            assertEquals(1, reconnects)
            assertEquals(2, wire.snapshots)
            assertEquals(2, wire.connections)
            assertEquals(0, wire.active)
        }
    }

    /** Apply the disturbance to only the first connection. Let further frames pass unchanged. */
    private class ControlledWire(private val accept: (String) -> Boolean) : Transport {
        private val transport = KtorTransport()
        var connections = 0
        var active = 0
        var snapshots = 0

        override suspend fun execute(request: Request): Reply {
            check(request.verb == Verb.GET && request.key == null)
            if ("/depth?" in request.url) snapshots++
            return transport.execute(request)
        }

        override fun socket(url: String): Flow<String> = flow {
            check(active == 0)
            active++
            val first = ++connections == 1
            try {
                transport.socket(url).collect { text ->
                    if (!first || accept(text)) emit(text)
                }
            } finally {
                active--
            }
        }

        override fun close() = transport.close()
    }
}
