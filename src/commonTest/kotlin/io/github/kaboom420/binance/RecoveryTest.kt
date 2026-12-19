package io.github.kaboom420.binance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest

class RecoveryTest {
    private fun trade(id: Long, extra: String = "") =
        """{"s":"BTCUSDT","a":$id,"p":"10.1","q":"3","f":1,"l":4,"T":19,"m":true$extra}"""

    @Test
    fun reconnectResumesFromLastEmissionAndMarksReplayedTrades() = runTest {
        val tape = Tape()
        val notifications = mutableListOf<Reconnect>()
        var attempts = 0
        tape.messages = {
            when (++attempts) {
                1 -> flow { emit(trade(41)); throw IllegalStateException("wire") }
                2 -> flowOf(trade(40), trade(41))
                else -> flowOf(trade(44, ""","nq":"2.00","E":20"""), trade(44), trade(45))
            }
        }
        tape.reply = {
            assertEquals(Verb.GET, it.verb)
            assertTrue(it.url.endsWith("/aggTrades?symbol=BTCUSDT&fromId=42&limit=2"))
            assertNull(it.key)
            Reply(200, "[${trade(42)},${trade(43)}]", emptyMap())
        }
        BinanceClient(demo(), tape).use { exchange ->
            val client = exchange.usdFutures
            val events = client.tradeFeed(btc) { notifications += it }.take(5).toList()
            assertEquals(listOf(41L, 42L, 43L, 44L, 45L), events.map { it.trade.id })
            assertEquals(listOf(42L, 43L), events.filter { it.source == TradeSource.REST }.map { it.trade.id })
            assertTrue(events.all { it.symbol == btc && it.trade.aggressor == Side.SELL })
            assertEquals("2.00", events[3].trade.normalQuantity?.text)
            assertEquals(20L, events[3].trade.eventTime)
            assertNull(events[1].trade.eventTime)
            assertEquals(listOf(1, 2), notifications.map { it.attempt })
            assertTrue(notifications.all { it.cause is BinanceException.Transport })
            assertTrue(notifications.first().delay in 0.5.seconds..1.seconds)
            assertTrue(notifications.last().delay in 1.seconds..2.seconds)
            assertEquals(3, attempts)
            assertEquals(1, tape.requests.size)
        }
    }

    @Test
    fun checkpointAndCursorArePerCollectorAndUseLongIds() = runTest {
        val tape = Tape()
        val start = 9_007_199_254_740_998L
        tape.messages = { flowOf(trade(start), trade(start + 1_003)) }
        tape.reply = {
            val from = it.url.substringAfter("fromId=").substringBefore('&').toLong()
            val limit = it.url.substringAfter("limit=").substringBefore('&').toInt()
            assertEquals(if (from == start + 1) 1_000 else 2, limit)
            Reply(200, (0 until limit).joinToString(",", "[", "]") { offset -> trade(from + offset) }, emptyMap())
        }
        BinanceClient(demo(), tape).use { exchange ->
            val client = exchange.usdFutures
            val feed = client.tradeFeed(btc, afterId = start, maxBackfill = 1_002)
            assertTrue(tape.sockets.isEmpty())
            val items = feed.take(1_003).toList()
            assertEquals((start + 1..start + 1_003).toList(), items.map { it.trade.id })
            assertEquals(TradeSource.WEBSOCKET, items.last().source)
            assertEquals(2, tape.requests.size)
            assertEquals(start + 1, feed.first().trade.id)
            assertEquals(3, tape.requests.size)
        }
    }

    @Test
    fun gapIsNeverSkippedWhenRecoveryIsIncompleteOrOverBudget() = runTest {
        val tape = Tape()
        tape.messages = { flowOf(trade(104)) }
        BinanceClient(demo(), tape).use { exchange ->
            val client = exchange.usdFutures
            val gap = assertFailsWith<BinanceException.TradeGap> {
                client.tradeFeed(btc, afterId = 101, maxBackfill = 1).first()
            }
            assertEquals(102L, gap.expectedId)
            assertEquals(104L, gap.observedId)
            assertTrue(tape.requests.isEmpty())
            for (bad in listOf("[]", "[${trade(102)}]", "[${trade(103)},${trade(102)}]", "[${trade(102)},${trade(102)}]")) {
                tape.reply = { Reply(200, bad, emptyMap()) }
                assertFailsWith<BinanceException.TradeGap> { client.tradeFeed(btc, afterId = 101).first() }
            }
            assertEquals(4, tape.requests.size)
            tape.reply = { Reply(429, "{}", mapOf("Retry-After" to "5")) }
            val error = assertFailsWith<BinanceException.Rejected> { client.tradeFeed(btc, afterId = 101).first() }
            assertEquals(5.seconds, error.usage.retryAfter)
            assertEquals(5, tape.requests.size)
            assertEquals(6, tape.sockets.size)
        }
    }

    @Test
    fun stopAtBudgetAndNeverReplayDownstreamOrProtocolFailures() = runTest {
        val tape = Tape()
        BinanceClient(demo(), tape).use { exchange ->
            val client = exchange.usdFutures
            val stream = client.tradeFeed(btc, reconnect = ReconnectPolicy(2))
            assertFailsWith<BinanceException.Transport> { stream.collect() }
            assertEquals(3, tape.sockets.size)
            tape.messages = { flowOf(trade(-1)) }
            assertFailsWith<BinanceException.Protocol> { stream.first() }
            tape.messages = { flow { throw CancellationException("end") } }
            assertFailsWith<CancellationException> { stream.first() }
            tape.messages = { flowOf(trade(12)) }
            assertFailsWith<BinanceException.Transport> { stream.collect { throw BinanceException.Transport() } }
            assertEquals(6, tape.sockets.size)
            assertFailsWith<IllegalArgumentException> { ReconnectPolicy(-1) }
            assertFailsWith<IllegalArgumentException> { ReconnectPolicy(initialDelay = Duration.ZERO) }
            assertFailsWith<IllegalArgumentException> { ReconnectPolicy(maxDelay = 0.5.seconds) }
            assertFailsWith<IllegalArgumentException> { client.tradeFeed(btc, afterId = -1) }
            assertFailsWith<IllegalArgumentException> { client.tradeFeed(btc, maxBackfill = 10_001) }
        }
    }

    @Test
    fun freshBookAndSocketAfterGap() = runTest {
        val tape = Tape()
        val notified = mutableListOf<Reconnect>()
        tape.messages = {
            if (tape.sockets.size == 1) flowOf(
                """{"s":"BTCUSDT","E":9,"T":8,"U":90,"u":101,"pu":89,"b":[],"a":[]}""",
                """{"s":"BTCUSDT","E":10,"T":9,"U":110,"u":112,"pu":109,"b":[],"a":[]}""",
            ) else flowOf("""{"s":"BTCUSDT","E":11,"T":10,"U":200,"u":205,"pu":199,"b":[],"a":[]}""")
        }
        tape.reply = {
            val second = tape.requests.size == 2
            val snapshot = if (second) 200 else 100
            val price = if (second) 7 else 9
            Reply(200, """{"lastUpdateId":$snapshot,"bids":[["$price","1"]],"asks":[["10","2"]]}""", emptyMap())
        }
        BinanceClient(demo(), tape).use { exchange ->
            val client = exchange.usdFutures
            val books = client.watchOrderBook(btc, levels = 1, snapshotLimit = 5) { notified += it }.take(2).toList()
            assertEquals(listOf(101L, 205L), books.map { it.lastUpdateId })
            assertEquals(listOf("9", "7"), books.map { it.bids.first().price.text })
            assertIs<BinanceException.BookOutOfSync>(notified.single().cause)
            assertEquals(2, tape.requests.size)
            assertEquals(2, tape.sockets.size)
        }
    }

    @Test
    fun oneClosedRouteCancelsTheOtherEvenIfThePeerClosesCleanly() = runTest {
        val tape = Tape()
        val active = CompletableDeferred<Unit>()
        var released = false
        tape.messages = { url ->
            flow {
                if ("/public/" in url) {
                    active.await()
                } else {
                    active.complete(Unit)
                    try {
                        awaitCancellation()
                    } finally {
                        released = true
                    }
                }
            }
        }
        BinanceClient(demo(), tape).use { exchange ->
            val client = exchange.usdFutures
            assertFailsWith<BinanceException.Transport> {
                exchange.stream(
                    client.channels.aggregateTradeStreams(btc.value),
                    client.channels.diffBookDepthStreams(btc.value),
                ).collect()
            }
            assertTrue(released)
        }
    }

    @Test
    fun stableConnectionRestoresTheReconnectBudget() = runTest {
        var connections = 0
        val upstream = flow {
            connections++
            delay(STABLE_CONNECTION)
            emit(connections)
            throw BinanceException.Transport()
        }
        val notifications = mutableListOf<Reconnect>()
        val policy = ReconnectPolicy(maxAttempts = 1)
        val items = upstream.recover(policy, { notifications += it }, testScheduler.timeSource).take(4).toList()
        assertEquals(listOf(1, 2, 3, 4), items)
        assertEquals(listOf(1, 1, 1), notifications.map { it.attempt })
    }

    @Test
    fun consecutiveFailuresStillExhaustTheBudget() = runTest {
        var connections = 0
        val upstream = flow<Int> {
            connections++
            delay(1.seconds)
            throw BinanceException.Transport()
        }
        assertFailsWith<BinanceException.Transport> {
            upstream.recover(ReconnectPolicy(maxAttempts = 3), {}, testScheduler.timeSource).collect()
        }
        assertEquals(4, connections)
    }
}
