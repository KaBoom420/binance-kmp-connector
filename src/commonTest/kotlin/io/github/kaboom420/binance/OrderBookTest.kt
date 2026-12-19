package io.github.kaboom420.binance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest

class OrderBookTest {
    @Test
    fun defaultsReadFiveHundredAndExposeTwentyLevelsOnEachSide() = runTest {
        val tape = Tape()
        val bids = (1..25).joinToString(",") { """["${100 - it}","1"]""" }
        val asks = (1..25).joinToString(",") { """["${100 + it}","1"]""" }
        tape.reply = {
            assertTrue(it.url.endsWith("/depth?symbol=BTCUSDT&limit=500"))
            Reply(200, """{"lastUpdateId":100,"bids":[$bids],"asks":[$asks]}""", emptyMap())
        }
        tape.messages = { flowOf("""{"s":"BTCUSDT","E":9,"T":8,"U":90,"u":101,"pu":89,"b":[],"a":[]}""") }
        BinanceClient(ApiConfig(), tape).use { exchange ->
            val client = exchange.usdFutures
            val book = client.orderBookFlow(btc).first()
            assertEquals(book, client.watchOrderBook(btc).first())
            assertEquals(20, book.bids.size)
            assertEquals(20, book.asks.size)
            assertEquals(Decimal("80"), book.bids.last().price)
            assertEquals(Decimal("120"), book.asks.last().price)
        }
    }

    private fun level(p: String, q: String = "1") = Level(Decimal(p), Decimal(q))
    private fun snapshot() = Depth(
        100L, listOf(level("9.00"), level("8"), level("7")), listOf(level("10"), level("11"), level("12")), 1, 1,
    )

    private fun delta(
        first: Long,
        last: Long,
        previous: Long,
        bids: List<Level> = emptyList(),
        asks: List<Level> = emptyList(),
    ) = DepthUpdate(btc, first, last, previous, bids, asks, 5, 6)

    @Test
    fun bridgeThenCheckPreviousIdAndApplyAbsoluteQuantities() {
        val state = LocalBook(snapshot(), 2)
        assertNull(state.apply(delta(90, 99, 89)))
        val first = state.apply(delta(98, 102, 97, listOf(level("09.0", "7"))))!!
        assertEquals(102L, first.lastUpdateId)
        assertEquals(2, first.bids.size)
        assertEquals("7", first.bids.first().quantity.text)
        assertNull(state.apply(delta(98, 102, 97)))
        val second = state.apply(delta(103, 105, 102, listOf(level("9", "0.00")), listOf(level("9.6"))))!!
        assertEquals("8", second.bids.first().price.text)
        assertEquals(listOf("9.6", "10"), second.asks.map { it.price.text })
        assertEquals("7", first.bids.first().quantity.text)
        val failure = assertFailsWith<BinanceException.BookOutOfSync> { state.apply(delta(107, 108, 106)) }
        assertEquals(BookIssue.SEQUENCE_GAP, failure.reason)
        assertEquals(105L, failure.updateId)
    }

    @Test
    fun decimalOrderingKeepsDistinctPricesBeyondDoublePrecision() {
        val state = LocalBook(snapshot(), 2)
        val change = listOf(level("9.0000000000000001"), level("9.0000000000000002"))
        val result = state.apply(delta(99, 100, 98, change))!!
        assertEquals(change.reversed(), result.bids)
    }

    @Test
    fun rejectUnbridgedCrossedInvalidAndUnknownDepth() {
        assertEquals(BookIssue.NO_BRIDGE, assertFailsWith<BinanceException.BookOutOfSync> {
            LocalBook(snapshot(), 1).apply(delta(101, 109, 99))
        }.reason)
        assertEquals(BookIssue.INSUFFICIENT_DEPTH, assertFailsWith<BinanceException.BookOutOfSync> {
            LocalBook(snapshot().copy(asks = emptyList()), 1)
        }.reason)
        assertEquals(BookIssue.CROSSED, assertFailsWith<BinanceException.BookOutOfSync> {
            LocalBook(snapshot(), 1).apply(delta(100, 100, 99, listOf(level("10.000"))))
        }.reason)
        assertFailsWith<BinanceException.Protocol> { LocalBook(snapshot().copy(lastUpdateId = -1), 1) }
        assertFailsWith<BinanceException.Protocol> { LocalBook(snapshot(), 2).apply(delta(102, 101, 100)) }
        for (invalid in listOf(level("0"), level("8", "-1"), level("1e4"))) {
            assertFailsWith<BinanceException.Protocol> {
                LocalBook(snapshot(), 1).apply(delta(100, 100, 99, listOf(invalid)))
            }
        }
        // An update at price 5 is outside the visible range and cannot replace a known price.
        assertFailsWith<BinanceException.BookOutOfSync> {
            LocalBook(snapshot(), 3).apply(delta(100, 101, 90, listOf(level("8", "0"), level("5"))))
        }
    }

    @Test
    fun coldFlowSubscribesBeforeSnapshotAndCancelsProducer() = runTest {
        val tape = Tape()
        var active = false
        var cancellations = 0
        tape.messages = {
            flow {
                active = true
                try {
                    emit("""{"s":"BTCUSDT","E":9,"T":8,"U":90,"u":97,"pu":89,"b":[],"a":[]}""")
                    emit("""{"s":"BTCUSDT","E":12,"T":11,"U":98,"u":102,"pu":97,"b":[["9","4"]],"a":[]}""")
                    awaitCancellation()
                } finally {
                    active = false
                    cancellations++
                }
            }
        }
        tape.reply = {
            assertTrue(active)
            assertTrue(it.url.endsWith("/depth?symbol=BTCUSDT&limit=5"))
            Reply(200, """{"lastUpdateId":100,"bids":[["9","1"]],"asks":[["10","2"]]}""", emptyMap())
        }
        BinanceClient(demo(), tape).use { exchange ->
            val client = exchange.usdFutures
            val flow = client.orderBookFlow(btc, levels = 1, snapshotLimit = 5)
            assertTrue(tape.requests.isEmpty())
            assertEquals("4", flow.first().bids.first().quantity.text)
            assertEquals(1, cancellations)
            assertEquals(102L, flow.first().lastUpdateId)
            assertEquals(2, cancellations)
            assertEquals(2, tape.requests.size)
            assertFailsWith<IllegalArgumentException> { client.orderBookFlow(btc, levels = 51, snapshotLimit = 50) }
            assertFailsWith<IllegalArgumentException> { client.orderBookFlow(btc, snapshotLimit = 22) }
            tape.messages = { flowOf() }
            assertTrue(flow.toList().isEmpty())
            assertEquals(2, tape.requests.size)
        }
    }
}
